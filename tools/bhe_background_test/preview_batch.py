"""Check the full equipment menu in fresh sessions sharing just one private copy of the game."""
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
from bhe_background_test.preview import LINGERING, make_preview_plan
from runtime_report import expected


def require(value, message):
    if not value:
        raise ValueError(message)


def plans(actors, persistent_only, timeout):
    slots = expected("all")
    require(len(actors) == len(set(actors)) and set(actors) <= {a for a, _ in slots}, "Duplicate or unknown actor")
    result = []
    for actor in actors:
        ids = sorted(w for a, w in slots if a == actor)
        if persistent_only:
            # A following normal action provides independent proof that the
            # next native preview was accepted. Adjacent specials share it.
            checks = {w for a, w in LINGERING if a == actor}
            ids = [w for i, w in enumerate(ids) if w in checks or (i and ids[i - 1] in checks)]
        if ids:
            result.append(make_preview_plan(actor, ids, timeout, track_lingering=True))
    require(result, "No matching weapons")
    return result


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
                and objects["since"] + 15 <= objects["tick"] and list(LINGERING[key]) in objects["objects"],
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
                and read(case / "background-plan.json") == plan and state["preview_menu_exited"]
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
        passed, released = validate_rows(state["menu_previews"], plan)
        ready += passed
        lingering.extend(released)
    return dict(cases=[c.name for c in cases], ready=ready, lingering=lingering, avoided_copy_bytes=avoided,
                exe=original["BaldrSky.exe"]["sha256"], patch=original["05ModBfe.pac"]["sha256"])


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--label", required=True, help="New case stem")
    parser.add_argument("--actors", type=int, nargs="+", default=list(range(103, 127)))
    parser.add_argument("--persistent-only", action="store_true")
    parser.add_argument("--item-timeout", type=int, default=75)
    parser.add_argument("--seed", type=Path, required=True, help="Separate test Save under target")
    parser.add_argument("--exe", type=Path, default=GAME / "BaldrSky.exe")
    parser.add_argument("--pac", type=Path, default=GAME / "05ModBfe.pac")
    parser.add_argument("--report", action="store_true", help="Verify existing sessions without launching a game")
    args = parser.parse_args()
    jobs = plans(args.actors, args.persistent_only, args.item_timeout)
    cases = [session.case_path(session.RUNTIME_ROOT, f"frida-background-{args.label}-{p['player_meka']}") for p in jobs]
    target = session.PROJECT_ROOT / "target"
    if not args.report:
        exe, seed = map(session.check_no_links, (args.exe, args.seed))
        require(exe.is_relative_to(target) and exe.name == "BaldrSky.exe" and seed.is_relative_to(target)
                and (seed / "Config.dat").is_file(), "Choose a managed EXE and independent save seed")
        pacs = overlays(args.pac)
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
                session.write_json(case / "background-plan.json", plan)
                ensure_idle()
                rc = session.launch_case(case, timeout=plan["timeout_ms"] / 1000 + 30, observe_gameplay=True,
                                         background_plan=plan, game_batch=batch)
                ensure_idle()
                require(rc == 0, "Session failed: " + case.name)
                state = read(case / "state.json")
                require(state["preview_menu_exited"], "Missing normal menu exit")
                passed, released = validate_rows(state["menu_previews"], plan)
                print(case.name, "ready", passed, "persistent", len(released), "seconds", round(time.monotonic() - begin, 1),
                      flush=True)
    result = verify(cases, jobs)
    print(json.dumps(result), flush=True)


if __name__ == "__main__":
    raise SystemExit(session.run_cli(main))
