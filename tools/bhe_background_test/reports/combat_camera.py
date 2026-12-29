"""Correlate the native menu, actor position, camera target and restored private save."""
import json
import struct
import sys

import bhe_runtime_session as session
from bhe_background_test import survival
from bhe_background_test.plans.camera import MASKS, checked_plan
from bhe_background_test.reports.camera_geometry import summarize
from bhe_background_test.stage import read, require


def mask(flags):
    require(len(flags) == 4 and all(type(v) is int and (v & 63) in {38, 42} for v in flags),
            'Unexpected stored camera choices')
    bits = sum(bool(v & 4) << i for i, v in enumerate(flags))
    require((bits & 6) != 6, 'The two camera presets are not exclusive')
    return bits


def expected_scale(distance, state):
    native = 256 if distance < 0 else min(320, max(192, 512 - (distance * 40 // 100)))
    if state & 1:
        if state & 4:
            return max(160, native * 5 // 8)
        if state & 2:
            return max(176, native * 3 // 4)
    return native


def config_mask(directory):
    sys.path.insert(0, str(session.PROJECT_ROOT / "tools/bfe_delivery"))
    from migrate_roster import unpack_config, equipment_start
    _, data = unpack_config(session.check_no_links(directory / "Config.dat").read_bytes())
    equipment_start(data, 127)
    return mask(struct.unpack_from('<4I', data, 4 + 0x872f68 - 0x870ca8))


def observation(plan, events):
    mode = plan['camera']
    rows = [e for e in events if e['type'] == 'camera_sample']
    require(rows, 'No follow target observed')
    camera = [e for e in events if e['type'] in ('camera_open', 'camera_change', 'camera_close')]
    if mode == 'survival':
        result = survival.validate({k: v for k, v in plan.items() if k != 'camera'}, events)
        require(not camera and result['frames'] >= plan['frames'], 'Unexpected Survival menu operation')
        before = state = mask(rows[0]['flags'])
        changes = []
    else:
        require(len(camera) >= 2 and camera[0]['type'] == 'camera_open' and camera[-1]['type'] == 'camera_close'
                and camera[0]['mode'] == mode, 'Camera menu did not finish')
        initial, final = camera[0]['before'], camera[-1]['after']
        before = previous = mask(initial['live'])
        state = MASKS[mode]
        changes = []
        for event in camera[1:-1]:
            ident = event['id']
            require(event['type'] == 'camera_change' and 311 <= ident <= 314, 'Unexpected menu action')
            require(event['parent'] == (311 if ident in (312, 313) else None), 'Camera choice has wrong parent')
            require(mask(event['before']['live']) == previous, 'Another input changed a camera setting')
            after = mask(event['after']['live'])
            changed = previous ^ after
            require(changed & (1 << (ident - 311)) and (changed == (1 << (ident - 311))
                    or changed == 6 and ident in (312, 313)), 'Unrelated camera option changed')
            changes.append(ident)
            previous = after
        require(state == previous == mask(final['live']) == mask(final['saved']), 'Failed to save camera choice')
        require(all(initial[key] == final[key] for key in ('coins', 'paid', 'earlyExit')),
                'Changing the camera changed an unrelated option or wallet')
        if mode in ('default', 'restart'):
            require(before == 0 and not changes and mask(initial['saved']) == 0, 'Camera did not start fully disabled')
        results = [e['result'] for e in events if e['type'] == 'background_stage_result']
        require(len(results) == 1 and results[0]['row'] == plan['stages'][0]['row']
                and results[0]['lastCounter'] - results[0]['firstCounter'] >= plan['frames'],
                'Incomplete battle observation')
    if mode == 'edge':
        inputs = [e for e in events if e['type'] == 'air_trial_input']
        require(any(e['edge'] == 0x801 for e in inputs) and any(e['active'] >= 0 for e in inputs),
                'A real boost and attack are required for an edge trial')
    ordinary = [s for s in rows if s['temporary'] <= 0]
    require(len(ordinary) >= 6, 'Insufficient ordinary camera samples')
    pair = (1, 3) if mode == 'survival' else (4, 6)
    phase = 2 if mode == 'survival' else 0
    takeover = [s for s in ordinary if s.get('phase', phase) == phase]
    require(len(takeover) >= 6, 'Did not reach the live battle camera')
    for s in ordinary:
        require(mask(s['flags']) == state and (s['outer'], s['mode']) == pair, 'Wrong battle mode or options')
        applied = state if s.get('phase', phase) == phase else 0
        require(s['target'] == expected_scale(s['distance'], applied), f"Incorrect camera target at {s['tick']}")
    shots = [s for s in rows if s.get('phase', phase) == phase]
    geometry = summarize(shots)
    if mode in ('default', 'off', 'restart', 'groupOff'):
        # The target alone cannot prove restoration. A stuck renderer could keep
        # the previous zoom while the setting and desired zoom already say OFF.
        require(geometry['settled'], 'No settled native viewport after switching off')
    return dict(mode=mode, before=before, mask=state, toggles=changes,
                battle='Survival 6' if mode == 'survival' else plan['stages'][0]['row'] + 1,
                observed=len(rows), ordinary=len(ordinary), active=len(takeover),
                targets=sorted({s['target'] for s in takeover}),
                scales=sorted({s['axes'][0] for s in ordinary}),
                peakHeight=max(s['height'] for s in shots), geometry=geometry)


def report(case):
    state = read(case / 'state.json')
    manifest = session.check_no_links(case / 'manifest.json')
    require(state.get('manifest_sha256') == session.file_record(manifest)['sha256']
            and read(manifest)['game_files'] == state.get('game_files') == state.get('game_files_after'),
            'Camera case files do not match the recorded game')
    plan = checked_plan(read(case / 'background-plan.json'))
    events = []
    with session.check_no_links(case / 'events.jsonl').open(encoding='utf-8') as stream:
        for line in stream:
            event = json.loads(line).get('message', {}).get('payload', {})
            name = event.get('type', '')
            if name.startswith(('camera_', 'survival_', 'air_trial_')) or name in ('exception','background_stage_result','background_complete'):
                events.append(event)
    bg = state.get('background') or {}
    budget = state.get('resource_budget') or {}
    require(state.get('background_plan') == plan and state.get('status') == 'exited' and state.get('exit_code') == 0
            and state.get('background_complete') and not state.get('failure')
            and state.get('external_write_count') == 0 and not state.get('guard_violations')
            and state.get('owned_process_exit_confirmed') and state.get('guard_cleanup_complete')
            and not state.get('cleanup_pending') and state.get('original_save_check', {}).get('unchanged')
            and state.get('original_base_check', {}).get('unchanged') and state.get('source_files_check')
            and all(state['source_files_check'].values()) and session.game_copies_reclaimed(case, state)
            and bg.get('foregroundSamples', 0) > 0 and bg.get('ownForegroundSamples') == 0
            and bg.get('plays', 0) > 0 and bg['plays'] == bg.get('mutedPlays')
            and budget.get('jobVerified') and not budget.get('desktopAlarm')
            and not any(e.get('exceptionType') == 'access-violation' for e in events)
            and [e for e in events if e.get('type') == 'background_complete'] == [bg],
            f"Camera case failed: {state.get('failure')} {state.get('background_error')}")
    summary = observation(plan, events)
    require(config_mask(case / 'docs' / session.SAVE_SUFFIX) == summary['mask'], 'Private Config.dat differs')
    return dict(case=case.name, **summary, muted=bg['mutedPlays'], foreground=bg['ownForegroundSamples'])
