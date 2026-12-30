"""Verify the initializer's actor, effect, voice and recovery against managed event logs."""
from collections import defaultdict
import hashlib
import json

from bhe_background_test import INITIALIZER_ARMS, INITIALIZER_VOICES
from bhe_background_test.initializer import PREFIX, SAVE, read, requests, require, scenarios
from bhe_background_test.controller import validate_template
from bhe_replay_input_fixture import compile_inputs
from bhe_runtime_session import check_no_links, file_record, write_json

RADIAL = [0, 0, 0, 100, 0, 700, 5, 156, 1, 255, 255, 255]
GROUPS = {a: a + 7 for a in range(103, 114)}
GROUPS.update({a: 121 + n for n, a in enumerate(range(114, 127))})


def journal(case):
    with check_no_links(case / 'events.jsonl').open(encoding='utf-8') as stream:
        for line, text in enumerate(stream, 1):
            event = json.loads(text).get('message', {}).get('payload', {})
            if event:
                yield dict(event, line=line)


def effect(start, release, events):
    actor, meka = start['actor'], start['meka']
    # Sou keeps the original BHE activation pose. Its burst runs six frames later.
    first = 20 if meka == 113 else 14
    # Sou slows the game during the burst. At tick +28, the fighter and renderer
    # can both be on WAZ frame 20. Require an independent same-tick sprite record.
    def same_frame(work):
        if meka != 113:
            return work['tick'] - start['tick'] == work['frame']
        return work['skill'] == 664 and work['tick'] >= start['tick'] + work['frame'] and any(
            pose['type'] == 'initializer_sprite' and pose.get('tick') == work['tick']
            and pose['frame'] == work['frame'] and pose['actor'] == actor and pose['meka'] == meka
            and pose['arm'] == work['arm'] and pose['group'] == work['group'] and pose['skill'] == work['skill']
            for pose in events)

    matches = [e for e in events if e['type'] == 'initializer_radial_work'
               and e['actor'] == actor == e['owner'] and e['meka'] == meka
               and e['group'] == GROUPS[meka] and e['arm'] == INITIALIZER_ARMS[meka]
               and e['skill'] == release['skill'] and first <= e['frame'] <= first + 2
               and same_frame(e) and e['tick'] < release['tick']]
    for work in matches:
        params = work.get('parameters', [])
        if (work['fields'] != RADIAL or work['counter'] != 2 or len(params) != 11
                or params[:3] != [0, 0, 100] or params[5:] != [0, 700, 5, 156, 1, 0xffffff]
                or not (0 <= params[3] < 800 and 0 <= params[4] < 600)):
            continue
        for e in events:
            if (e['type'] == 'initializer_radial_reset' and e['actor'] == actor and e['meka'] == meka
                    and e['seq'] == work['seq'] and e['manager'] == work['manager'] and e['counter'] == 0
                    and e['parameters'][2] == 0 and e['tick'] >= release['tick'] and work['line'] < e['line']):
                return dict(frame=work['frame'], offset=work['tick'] - start['tick'], center=params[3:5],
                            parameters=params, fields=work['fields'], activeCounter=work['counter'],
                            resetCounter=e['counter'], resetOffset=e['tick'] - start['tick'],
                            lines=[work['line'], e['line']])
    return None


def voice(start, release, events):
    actor, meka = start['actor'], start['meka']
    if meka == 113:
        # Either of Sou's original, equally weighted lines may play at frame 3.
        arm, group, numbers = INITIALIZER_ARMS[meka], 40, (98, 134)
    else:
        arm, group, number = INITIALIZER_VOICES[meka]
        numbers = (number,)
    scoped = []
    for e in events:
        if not e['type'].startswith('background_voice_'):
            continue
        identity = e.get('actor') or {}
        if (identity.get('actor') == actor and identity.get('meka') == meka
                and identity.get('active') == arm and identity.get('group') == GROUPS[meka]
                and identity.get('skill') == release['skill'] and start['tick'] <= e['tick'] < release['tick']):
            scoped.append(e)
    requests = [e for e in scoped if e['type'] == 'background_voice_request' and e['phase'] == 'enter'
                and e['source'] == 'direct' and e['argsSigned'][2] == group and e['argsSigned'][3] in numbers
                and e['tick'] == start['tick'] + 3]
    for request in requests:
        number = request['argsSigned'][3]
        clips = {}
        for e in scoped:
            if (e['line'] <= request['line'] or e.get('association') != 'actor'
                    or e.get('group') != group or e.get('voiceNo') != number):
                continue
            key = e['playSeq'], e.get('sample'), e.get('fileName')
            if e['type'] == 'background_voice_clip' and e['loaded'] and e['fileName']:
                clips[key] = e
            if (e['type'] == 'background_voice_audio' and key in clips and e['volume'] == -10000
                    and e['hresult'] >= 0 and e['played'] and request['tick'] <= e['tick']):
                return dict(group=group, number=number, file=e['fileName'], volume=e['volume'],
                            requestOffset=request['tick'] - start['tick'], playOffset=e['tick'] - start['tick'],
                            lines=[request['line'], clips[key]['line'], e['line']])
    return None


def poses(start, release, events):
    changes = []
    previous = None
    for e in events:
        if (e['type'] != 'initializer_sprite' or e['actor'] != start['actor'] or e['meka'] != start['meka']
                or e['arm'] != start['active'] or e['group'] != start['group'] or e['skill'] != release['skill']
                or not start['tick'] <= e['tick'] < release['tick']):
            continue
        image = tuple(e[k] for k in ('motion', 'pose', 'sprite', 'flags'))
        if image != previous:
            changes.append(dict(offset=e['tick'] - start['tick'], frame=e['frame'], motion=e['motion'],
                                pose=e['pose'], sprite=e['sprite'], flags=e['flags'], line=e['line']))
            previous = image
    return changes


def activation(start, events):
    meka = start['meka']
    arm = INITIALIZER_ARMS[meka]
    require(start['weapon'] == start['active'] == arm and start['group'] == GROUPS[meka],
            'Wrong initializer or actor WAZ group')
    release = next((e for e in events if e['type'] == 'gameplay_release_or_cancel'
                    and e['actor'] == start['actor'] and e['active'] == arm and e['meka'] == meka
                    and e['group'] == start['group'] and e['tick'] > start['tick']), None)
    if release is None:
        return None
    return dict(meka=meka, weapon=arm, group=start['group'], skill=release['skill'],
                startTick=start['tick'], releaseTick=release['tick'], effect=effect(start, release, events),
                poses=poses(start, release, events),
                voice=voice(start, release, events) if meka in INITIALIZER_VOICES or meka == 113 else None)


def valid(entry):
    return bool(entry and entry['effect'] and (entry['meka'] not in INITIALIZER_VOICES or entry['voice']))


def paired_reset(positive, negative):
    key = positive['weapon']
    arm = INITIALIZER_ARMS[positive['actor']]
    require(positive['actor'] == negative['actor'] and positive['seed'] == negative['seed']
            and positive['inputs'][:-1] == negative['inputs'] and positive['inputs'][-1][2] == ['B', 'C'],
            'Control changed the original seed or ordinary-button timing')
    expected_frames = sorted(start for start, _, keys in positive['inputs'] if keys != ['right'])
    return (positive['starts'] == [key, arm, key] and positive['frames'] == expected_frames
            and valid(positive['activation']) and negative['starts'] == [key]
            and negative['frames'] == [30] and negative['activation'] is None)


def verify_controls(items):
    for positive, negative in zip(items[1::2], items[2::2], strict=True):
        positive['pairedReset'] = paired_reset(positive, negative)
    return [item['weapon'] for item in items[1::2]] == [0, 1, 2] and all(
        item['pairedReset'] for item in items[1::2])


def training(plan, state, events):
    rounds = state['background_rounds']
    actors = list(dict.fromkeys(r['player_meka'] for r in plan['rounds']))
    solo = len(actors) == len(plan['rounds'])
    specs = scenarios(actors, solo)
    by_round = defaultdict(list)
    for e in events:
        if e.get('roundId'):
            by_round[e['roundId']].append(e)
    summaries, ok = [], True
    for spec, row, expected in zip(specs, rounds, plan['rounds'], strict=True):
        ident, slot = spec['actor'], spec['slot']
        monitor = row['observer']
        player = monitor['epoch']['player']
        records = by_round[slot]
        raw, _ = compile_inputs(dict(frames=expected['frames'], tail_frames=30, ranges=[
            dict(start=x, end=y, held=keys) for x, y, keys in spec['inputs']]))
        require(row['roundId'] == row['replaySlot'] == expected['replay_slot'] == expected['round_id'] == slot
                and monitor['roundId'] == monitor['replaySlot'] == slot
                and expected['player_meka'] == row['initialState']['player']['meka'] == ident
                and expected['equipment_ids'] == requests([ident])[0]['equipment'] and expected['enemy_cpu'] == 0
                and monitor['valid'] and monitor['inputFrames'] == expected['frames']
                and monitor['inputSha256'] == expected['input_sha256'] == hashlib.sha256(raw).hexdigest()
                and monitor['seedSha256'] == expected['seed_sha256']
                and monitor['replaySha256'] == expected['replay_sha256'], 'Playback identity or input mismatch')
        starts = [e for e in records if e['type'] == 'gameplay_start' and e['actor'] == player
                  and e['meka'] == ident and e['previewMode'] == 0]
        arms = [e['weapon'] for e in starts]
        trigger = next((e for e in starts if e['weapon'] == INITIALIZER_ARMS[ident]), None)
        entry = activation(trigger, records) if trigger else None
        restored = (row['naturallyClosed'] and row['lifecycleExited'] and row['exitState']['flagsExited']
                    and row['exitState']['trainingReady'] and row['naturalEnd']['player']['active'] == -1)
        frames = [e['lastReplayFrame'] for e in starts]
        summaries.append(dict(**spec, starts=arms, frames=frames, activation=entry, restored=restored,
                              seed=monitor['seedSha256']))
        ok &= bool(restored and (not trigger or valid(entry)) and (spec['reset'] or trigger is None))
    for actor in actors:
        items = [item for item in summaries if item['actor'] == actor]
        arm = INITIALIZER_ARMS[actor]
        ok &= items[0]['starts'] == [arm] and items[0]['frames'] == [30] and valid(items[0]['activation'])
        if actor in INITIALIZER_VOICES and not solo:
            ok &= verify_controls(items)
    return summaries, ok


def report(case, work):
    state = read(case / 'state.json')
    plan = read(case / 'background-plan.json')
    label = case.name.removeprefix(PREFIX)
    events = list(journal(case))
    bg = state['background']
    cleanup = state['input_copy_cleanup']
    require(state['status'] == 'exited' and state['exit_code'] == 0 and state['background_complete']
            and not state['guard_violations'] and not state['external_write_count']
            and state['original_save_check']['unchanged'] and state['original_base_check']['unchanged']
            and all(state['source_files_check'].values()) and state['guard_cleanup_complete']
            and state['owned_process_exit_confirmed'] and not state['cleanup_pending'] and not cleanup['errors']
            and not cleanup['retained_changed_or_unique'] and cleanup['removed_bytes'] > 0
            and bg['foregroundSamples'] > 0 and bg['ownForegroundSamples'] == 0
            and bg['mutedPlays'] == bg['plays'] == bg['successfulPlays'] > 0, 'Unsafe or incomplete case')
    require(not any(e['type'] in ('initializer_observer_error', 'background_error', 'background_voice_diagnostic_error')
                    for e in events), 'Observation error')
    if plan['mode'] == 'create_templates':
        rows = [validate_template(case / SAVE / ('Replay%03d.dat' % item['replay_slot']), item)
                for item in plan['templates']]
        ok = len(rows) == len(state['template_readbacks']) and not state.get('template_error')
    elif plan['mode'] == 'menu_preview':
        row, = state['menu_previews']
        require(row['status'] == 'passed' and len(row['chain']) == 5 and state['preview_menu_exited'],
                'Expected a complete native preview')
        require(row['chain']['start']['meka'] == plan['player_meka'], 'Wrong preview actor')
        rows = [activation(row['chain']['start'], events)]
        ok = valid(rows[0])
    else:
        require(plan['mode'] == 'replay_batch', 'Unexpected initializer plan')
        rows, ok = training(plan, state, events)
    summary = dict(case=case.name, mode=plan['mode'], passed=ok, rows=rows,
                   eventsSHA256=file_record(case / 'events.jsonl')['sha256'],
                   files={k: v['sha256'] for k, v in state['game_files'].items() if k.endswith(('.pac', '.exe'))},
                   muted=bg['mutedPlays'], foreground=bg['ownForegroundSamples'],
                   foregroundSamples=bg['foregroundSamples'], originalSaveUnchanged=True,
                   externalWrites=state['external_write_count'], reclaimedBytes=cleanup['removed_bytes'])
    write_json(work / (label + '.json'), summary)
    print(label, plan['mode'], len(rows), 'passed' if ok else 'incomplete', flush=True)
    return 0 if ok else 2
