"""Isolated practice templates and playback under one managed game batch."""
from pathlib import Path

import bhe_runtime_session as session
from bhe_background_test.initializer import GAME, ensure_idle, read, require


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
