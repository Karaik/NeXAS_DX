"""Series of isolated battle cases launched with the same pinned game and private save chain."""
import os
from pathlib import Path

import bhe_runtime_session as session
from bhe_background_test.initializer import GAME, ensure_idle, overlays
from bhe_background_test.stage import WORK, require, read


def play_series(exe, pac, seed, cases, plans):
    """Reuse only an unchanged verified game. Each process owns its documents and settings."""
    from bhe_background_test.controller import script_for_case
    from bhe_background_test.survival import preflight
    require(seed is not None and cases and len(cases) == len(plans) == len(set(cases))
            and not any(c.exists() for c in cases), 'Choose fresh cases and an independent seed')
    temporary = session.check_no_links(WORK / 'tmp')
    temporary.mkdir(parents=True, exist_ok=True)
    os.environ.update(TEMP=str(temporary), TMP=str(temporary), TMPDIR=str(temporary))
    exe, seed = map(session.check_no_links, (exe, seed))
    require(exe.name == 'BaldrSky.exe' and exe.is_relative_to(session.PROJECT_ROOT / 'target')
            and seed.is_relative_to(session.PROJECT_ROOT / 'target') and (seed / 'Config.dat').is_file(),
            'Use managed inputs under target')
    pacs = overlays(pac)
    for plan in plans:
        script_for_case(exe, None, plan)
    ensure_idle()
    finished = []
    with session.artifact_use_leases([GAME, exe, seed, *pacs]), session.PrivateGameBatch() as batch:
        for case, plan in zip(cases, plans, strict=True):
            ensure_idle()
            if plan.get('survival'):
                preflight(seed, session.check_no_links(pac or GAME / '05ModBfe.pac'))
            print('Starting', case.name, flush=True)
            session.prepare_case(base_dir=GAME, exe_path=exe, pac_paths=pacs, case_name=case.name,
                                 save_dir=Path.home() / 'Documents' / session.SAVE_SUFFIX, save_seed_dir=seed,
                                 game_batch=batch)
            session.write_json(case / 'background-plan.json', plan)
            ensure_idle()
            rc = session.launch_case(case, timeout=plan['timeout_ms'] / 1000 + 30, observe_gameplay=True,
                                     background_plan=plan, game_batch=batch)
            ensure_idle()
            require(rc == 0, f'Private case failed: {case.name} ({rc})')
            finished.append(case)
            state = read(case / 'state.json')
            if plan.get('upgrades') and state['background'].get('stageCount') == 0:
                break  # Refused purchase. Report it before attempting any subsequent case.
            seed = case / 'docs' / session.SAVE_SUFFIX
    return finished
