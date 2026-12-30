"""Check equipment menus in isolated sessions or a single ordered training visit."""
import argparse
import json
from pathlib import Path
import sys
import time

sys.dont_write_bytecode = True
TOOLS = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(TOOLS))
sys.path.insert(0, str(TOOLS / "bfe_delivery"))

import bhe_runtime_session as session
from bhe_background_test.controller import script_for_case
from bhe_background_test.initializer import GAME, ensure_idle, overlays
from bhe_background_test.plans.preview import LINGERING, make_preview_plan, observation_ticks
from bhe_background_test.plans.preview_series import SeriesEvidence, make_series_plan
from bhe_background_test.host.responsiveness import PreviewBudget, Progress, limited_io
from runtime_report import expected


def require(value, message):
    if not value:
        raise ValueError(message)


def plans(actors, persistent_only, timeout, *, skip_first=0, limit=None, weapons=None):
    slots = expected("all")
    if 0 in actors:
        slots.update((0, w) for w in (*range(152), 153, 154))
    require(len(actors) == len(set(actors)) and set(actors) <= {a for a, _ in slots}, "Duplicate or unknown actor")
    require(type(skip_first) is int and skip_first >= 0, "Negative skip count")
    require(limit is None or (type(limit) is int and limit > 0), "Non-positive limit")
    require(weapons is None or (weapons and not persistent_only), "Specify weapons or persistent-only")
    result = []
    for actor in actors:
        ids = sorted(w for a, w in slots if a == actor)
        if weapons is not None:
            require(all(type(w) is int and w in ids for w in weapons) and len(weapons) == len(set(weapons)),
                    f"Duplicate or unavailable weapon for actor {actor}")
            ids = weapons
        elif persistent_only:
            # A following normal action provides independent proof that the
            # next native preview was accepted. Adjacent specials share it.
            checks = {w for a, w in LINGERING if a == actor}
            ids = [w for i, w in enumerate(ids) if w in checks or (i and ids[i - 1] in checks)]
        # Skip per actor after filtering. Rebuild object checks for the exact
        # remaining IDs, including lists with hidden slots (Tooru 63 and 64).
        ids = ids[skip_first:][:limit]
        if ids:
            result.append(make_preview_plan(actor, ids, timeout, track_lingering=True))
    require(result, "No matching weapons")
    return result


def from_slot(jobs, actor, weapon):
    """Select an inclusive starting slot, without crediting or editing any older session."""
    for i, job in enumerate(jobs):
        if job["player_meka"] == actor:
            ids = job["weapon_ids"]
            require(type(actor) is int and type(weapon) is int and weapon in ids,
                    "Starting weapon not present in the selected equipment menu")
            tail = make_preview_plan(actor, ids[ids.index(weapon):], job["item_timeout_ms"] // 1000,
                                     track_lingering=True)
            return [tail, *jobs[i + 1:]]
    raise ValueError("Starting actor not present in selection")


def validate_rows(rows, plan):
    require([r["weapon"] for r in rows] == plan["weapon_ids"], "Incomplete preview batch")
    ready, lingering = 0, []
    for i, row in enumerate(rows):
        key = row["meka"], row["weapon"]
        chain = row["chain"]
        start, match = chain.get("start", {}), chain.get("match", {})
        require(key[0] == plan["player_meka"] and key == (start.get("meka"), start.get("weapon"))
                and row.get("selected") is True and start.get("previewMode") == 1
                and match.get("startSeq") == start.get("startSeq") and "request" in chain, f"Missing START for {key}")
        if row["status"] == "passed":
            require("candidate" in chain and "ready" in chain and chain["ready"]["tama"] == 0
                    and chain["ready"]["script"] == 0, f"Missing READY for {key}")
            ready += 1
            continue
        objects, release = chain.get("objects", {}), chain.get("release", {})
        require(row["status"] == "lingering" and key in LINGERING and "ready" not in chain
                and release.get("actor") == start["actor"] == objects.get("actor")
                and release.get("active") == key[1] and start["tick"] <= release["tick"] <= objects["since"]
                and objects["since"] + observation_ticks(*key) <= objects["tick"] and list(LINGERING[key]) in objects["objects"],
                f"Unverified preview for {key}: {row['status']}")
        if i + 1 < len(rows):
            following = rows[i + 1]["chain"]
            require(row.get("confirmedBy") == "next_start" and "match" in following
                    and following["request"]["tick"] >= objects["tick"], f"Missing next action for {key}")
        else:
            require(row.get("confirmedBy") == "menu_exit", f"Missing normal exit for {key}")
        lingering.append(dict(actor=key[0], weapon=key[1], action=LINGERING[key],
                              start=start["tick"], release=release["tick"], observed=objects["tick"],
                              confirmed=row["confirmedBy"]))
    return ready, lingering


def read(path):
    return json.loads(session.check_no_links(path).read_bytes())


def validate_limits(limits):
    require(isinstance(limits, dict) and limits.get("jobVerified") is True
            and limits.get("exitOnJobClose") is True and limits.get("belowNormal") is True
            and limits.get("cpuPercentLimit") == PreviewBudget.RATE / 100
            and "desktopAlarm" in limits and limits["desktopAlarm"] is None
            and limits.get("desktopSamples", 0) >= 8, "Missing or failed preview limits")


def validate_case(case, state, plan):
    if "menus" not in plan:
        return validate_rows(state["menu_previews"], plan)
    # Replay the event stream independently. A summary flag alone cannot
    # prove that all B inputs landed or each menu returned to training.
    tracker = SeriesEvidence(plan)
    lifecycle = []
    restarts, sets = {}, {}
    with session.check_no_links(case / "events.jsonl").open(encoding="utf-8") as log:
        for line in log:
            event = json.loads(line)
            kind = event.get("event")
            if kind in ("created_suspended", "resumed", "preview_limits_verified", "preview_limits_final"):
                lifecycle.append(kind)
                if kind in ("created_suspended", "resumed"):
                    require(event.get("process") == state["process"], "Unexpected game identity")
                else:
                    limits = event.get("limits")
                    validate_limits(limits)
                    if kind == "preview_limits_final":
                        require(tracker.menu_exited and limits == state.get("resource_budget")
                                and 0 <= limits["firstReportSeconds"] <= Progress.FIRST
                                and 0 <= limits["maxReportGapSeconds"] <= Progress.GAP,
                                "Missing or changed final preview limits")
            message = event.get("message", {})
            if message.get("type") == "send":
                payload = message["payload"]
                if payload.get("type") == "background_complete":
                    require(payload == state["background"], "Changed final background evidence")
                if payload.get("type") == "weapon_set_restart":
                    actor = payload["actor"]
                    require(actor not in restarts, "Repeated SET restart")
                    restarts[actor], sets[actor] = payload, []
                if payload.get("type") == "weapon_set_readback":
                    require(payload["actor"] in sets, "Unexpected SET readback")
                    sets[payload["actor"]].append(payload)
                tracker.consume(payload)
    for menu in plan["menus"]:
        if not menu.get("check_sets"):
            continue
        actor = menu["player_meka"]
        require(actor in restarts and len(sets[actor]) == 20, "Missing SET readbacks")
        first = restarts[actor]
        require(any(153 <= w < 256 for w in first["original"]) and len(first["original"]) == 14
                and all(r["selected"] == (first["selected"] + i) % 20 and len(r["equipped"]) == 14
                        for i, r in enumerate(sets[actor], 1))
                and sets[actor][-1]["equipped"] == first["original"], "Incomplete high-ID SET cycle")
    require(lifecycle == ["created_suspended", "preview_limits_verified", "resumed", "preview_limits_final"]
            and tracker.menu_exited and tracker.results == state["menu_previews"],
            "Incomplete or inconsistent preview series evidence")
    ready, lingering = 0, []
    for menu, request in zip(tracker.menus, plan["menus"], strict=True):
        passed, released = validate_rows(menu.results, request)
        ready += passed
        lingering.extend(released)
    return ready, lingering


def verify(cases, jobs):
    # Every transfer has a matching entry on the next case. Only the final
    # case may report that files were removed. Never count moves as deletion.
    original = None
    ready = avoided = 0
    lingering = []
    for i, (case, plan) in enumerate(zip(cases, jobs, strict=True)):
        manifest, state = read(case / "manifest.json"), read(case / "state.json")
        bg, cleanup = state["background"], state["input_copy_cleanup"]
        files = manifest["game_files"]
        original = original or files
        require(files == original == state["game_files"] == state["game_files_after"]
                and session.file_record(case / "manifest.json")["sha256"] == state["manifest_sha256"]
                and json.dumps(read(case / "background-plan.json"), sort_keys=True) == json.dumps(plan, sort_keys=True)
                and state["preview_menu_exited"]
                and state["status"] == "exited" and state["exit_code"] == 0 and state["background_complete"]
                and state["owned_process_exit_confirmed"] and state["guard_cleanup_complete"]
                and not state["cleanup_pending"] and not state["guard_violations"] and not state["external_write_count"]
                and state["original_save_check"]["unchanged"] and state["original_base_check"]["unchanged"]
                and bool(state["source_files_check"]) and all(state["source_files_check"].values())
                and bg["plays"] == bg["mutedPlays"] > 0 and bg["foregroundSamples"] > 0 and not bg["ownForegroundSamples"]
                and not cleanup.get("errors") and not cleanup.get("retained_changed_or_unique")
                and manifest.get("game_reused_from") == (cases[i - 1].name if i else None),
                f"Failed runtime or source check in {case}")
        if i + 1 < len(cases):
            require(cleanup.get("transferred_to") == cases[i + 1].name and not (case / "game").exists()
                    and not cleanup["removed"] and cleanup["transferred_bytes"] == sum(x["size"] for x in files.values()),
                    f"Missing handoff in {case}")
            avoided += cleanup["transferred_bytes"]
        else:
            require(sorted(cleanup["removed"]) == sorted(files) and not any(p.is_file() for p in (case / "game").rglob("*")),
                    f"Incomplete cleanup in {case}")
        passed, released = validate_case(case, state, plan)
        ready += passed
        lingering.extend(released)
    return dict(cases=[c.name for c in cases], ready=ready, lingering=lingering, avoided_copy_bytes=avoided,
                exe=original["BaldrSky.exe"]["sha256"], patch=original["05ModBfe.pac"]["sha256"])


def skip_verified(jobs, label):
    """Only a successful, independently replayed series can supply exclusions."""
    case = session.case_path(session.RUNTIME_ROOT, f"frida-background-{label}-series")
    previous = read(case / "background-plan.json")
    require("menus" in previous, "Expected a completed --one-process case")
    verify([case], [previous])
    done = {(m["player_meka"], w) for m in previous["menus"] for w in m["weapon_ids"]}
    remaining = []
    skipped = 0
    for menu in jobs:
        actor = menu["player_meka"]
        ids = [w for w in menu["weapon_ids"] if (actor, w) not in done]
        skipped += len(menu["weapon_ids"]) - len(ids)
        if ids:
            remaining.append(make_preview_plan(actor, ids, menu["item_timeout_ms"] // 1000, track_lingering=True))
    require(skipped, "No verified weapons overlap this selection")
    require(remaining, "All selected weapons have already been verified")
    return remaining, read(case / "manifest.json"), skipped


def require_same_inputs(case, previous):
    # Compare existing staging hashes, not just EXE/patch names. No extra
    # scans of the original game tree or writes to the previous case.
    current = read(case / "manifest.json")
    for field in ("game_files", "save_seed_files"):
        require(previous.get(field) and previous[field] == current.get(field),
                f"Cannot reuse preview results with different {field}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--label", required=True, help="New case stem")
    parser.add_argument("--actors", type=int, nargs="+", default=list(range(103, 127)))
    parser.add_argument("--one-process", action="store_true", help="Return to training between actors without restarting")
    parser.add_argument("--skip-first", type=int, default=0, metavar="N", help="Skip the first N items of each menu")
    parser.add_argument("--skip-tested", metavar="LABEL", help="Exclude verified pairs from a prior --one-process case")
    parser.add_argument("--limit", type=int, metavar="N", help="Check at most N remaining items per actor")
    parser.add_argument("--check-sets", action="store_true", help="Reopen high-ID loadouts and read all 20 native SETs")
    parser.add_argument("--check-columns", action="store_true", help="Switch 1/2/3 columns and inspect the last page before the first three previews")
    parser.add_argument("--weapons", type=int, nargs="+", help="Explicit ordered weapon IDs for every selected actor")
    parser.add_argument("--resume-at", nargs=2, type=int, metavar=("ACTOR", "WEAPON"),
                        help="Start at this visible slot (inclusive), keeping all later actors intact")
    parser.add_argument("--persistent-only", action="store_true")
    parser.add_argument("--item-timeout", type=int, default=75)
    parser.add_argument("--seed", type=Path, help="Separate test Save under target (required to launch)")
    parser.add_argument("--exe", type=Path, default=GAME / "BaldrSky.exe")
    parser.add_argument("--pac", type=Path, default=GAME / "05ModBfe.pac")
    parser.add_argument("--report", action="store_true", help="Verify existing sessions without launching a game")
    args = parser.parse_args()
    if args.check_columns and args.weapons == [255, 254, 253]:
        require(not args.persistent_only and args.one_process and args.actors == [113, 0],
                "Use the dedicated 256-row stress fixture")
        jobs = [make_preview_plan(actor, args.weapons, args.item_timeout, check_columns=True) for actor in args.actors]
    else:
        jobs = plans(args.actors, args.persistent_only, args.item_timeout, skip_first=args.skip_first,
                     limit=args.limit, weapons=args.weapons)
    if args.check_sets:
        require(args.check_columns and args.one_process, "SET checks require the one-process column route")
    if args.check_columns:
        require(not (args.resume_at or args.skip_tested or args.skip_first or args.limit or args.persistent_only),
                "Provide tail IDs for the column check")
        if not args.weapons:
            samples = {0: [154, 153, 112, 25, 53], 113: [212, 211, 210, 0, 152, 153, 154, 174]}
            require(set(args.actors) <= samples.keys(), "Column checks need Kou or Sou")
            for j in jobs:
                j["weapon_ids"] = samples[j["player_meka"]]
        jobs = [make_preview_plan(j["player_meka"], j["weapon_ids"], args.item_timeout,
                                  track_lingering=True, check_columns=True, check_sets=args.check_sets) for j in jobs]
    if args.resume_at is not None:
        require(args.one_process and not (args.persistent_only or args.skip_first or args.limit or
                                          args.weapons or args.skip_tested),
                "Use --resume-at with --one-process and no other slot filters")
        jobs = from_slot(jobs, *args.resume_at)
    if args.skip_tested is not None:
        require(args.one_process and args.label != args.skip_tested, "Use --one-process and a distinct earlier label")
        jobs, previous, skipped = skip_verified(jobs, args.skip_tested)
    if args.one_process:
        jobs = [make_series_plan(jobs)]
    cases = [session.case_path(session.RUNTIME_ROOT, f"frida-background-{args.label}-{p.get('player_meka', 'series')}")
             for p in jobs]
    target = session.PROJECT_ROOT / "target"
    if not args.report:
        require(args.seed is not None, "A separate --seed is required to launch")
        exe, seed = map(session.check_no_links, (args.exe, args.seed))
        require(exe.is_relative_to(target) and exe.name == "BaldrSky.exe" and seed.is_relative_to(target)
                and (seed / "Config.dat").is_file(), "Choose a managed EXE and independent save seed")
        pacs = overlays(args.pac)
        if args.weapons == [255, 254, 253]:
            from bhe_background_test.weapon_limit import verify_fixture
            verify_fixture(pacs[-1])
        require(not any(c.exists() for c in cases), "Choose a fresh case label")
        for plan in jobs:
            script_for_case(exe, None, plan)
        ensure_idle()
        with session.artifact_use_leases([GAME, exe, seed, *pacs]), session.PrivateGameBatch() as batch:
            for case, plan in zip(cases, jobs, strict=True):
                ensure_idle()
                begin = time.monotonic()
                session.prepare_case(base_dir=GAME, exe_path=exe, pac_paths=pacs, case_name=case.name,
                                     save_dir=Path.home() / "Documents" / session.SAVE_SUFFIX,
                                     save_seed_dir=seed, game_batch=batch)
                if args.skip_tested is not None:
                    require_same_inputs(case, previous)
                session.write_json(case / "background-plan.json", plan)
                ensure_idle()
                rc = session.launch_case(case, timeout=plan["timeout_ms"] / 1000 + 30, observe_gameplay=True,
                                         background_plan=plan, game_batch=batch)
                ensure_idle()
                require(rc == 0, "Session failed: " + case.name)
                state = read(case / "state.json")
                require(state["preview_menu_exited"], "Missing normal menu exit")
                passed, released = validate_case(case, state, plan)
                print(case.name, "ready", passed, "persistent", len(released), "seconds", round(time.monotonic() - begin, 1),
                      flush=True)
    result = verify(cases, jobs)
    if args.skip_tested is not None:
        require_same_inputs(cases[0], previous)
        result.update(skipped_verified=skipped, verified_from=args.skip_tested)
    print(json.dumps(result), flush=True)


if __name__ == "__main__":
    with limited_io():
        raise SystemExit(session.run_cli(main))
