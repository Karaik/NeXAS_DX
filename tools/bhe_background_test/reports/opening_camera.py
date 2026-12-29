"""Measure opening shots from captured CMeka anchors and native viewport bounds.

Read only the private case. The camera reports a square culling box; the
physical picture is 4:3. Project its vertical extent from the horizontal span.
The result describes anchor visibility, not occlusion or sprite pixels.
"""
import argparse
import json
from pathlib import Path
import sys

TOOLS = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(TOOLS))
from bhe_background_test.stage import PREFIX, read, require, session


def visible(sample, expected):
    left, top, right, bottom, width, height, *_ = sample['viewport']
    require(right - left == width > 0 and bottom - top == height > 0, 'Invalid camera extent')
    rows = {slot: (unit, x, y - z) for slot, unit, x, y, z in sample['units'] if slot in expected}
    require({slot: a[0] for slot, a in rows.items()} == expected, 'Unexpected actor in camera sample')
    return [slot for slot, (_, x, y) in sorted(rows.items())
            if left <= x <= right and abs(2 * y - top - bottom) * 4 <= 3 * width]


def summarize(samples, item):
    slots = {i: e['mekaId'] for i, e in enumerate(item['opening'], 1)}
    require(samples and slots, 'Missing camera samples')
    # The 40-centisecond handoff to the player is a 24-tick interpolation.
    # The player close-up uses a 60-tick transition from 300% to 100%.
    def handoff(sample):
        axis = sample['axes'][0]
        return axis[2] == 24 and axis[6] == 256

    end = next((i for i, row in enumerate(samples) if handoff(row)), None)
    require(end is not None, 'Player handoff was not observed')
    player = [i for i, row in enumerate(samples[:end])
              if row['axes'][0][2] == 60 and row['axes'][0][5:] == [768, 256]]
    require(player, 'Missing player entry shot')
    start = player[-1] + 1
    # The map rectangle is updated on the following tick. Skip the first mixed
    # sample when transitioning from the player to the enemy introduction.
    frames = samples[start + 1:end]
    require(len(frames) >= 3, 'Missing enemy introduction')
    coverage = {i: 0 for i in slots}
    peak = 0
    shots = []
    for frame in frames:
        seen = visible(frame, slots)
        peak = max(peak, len(seen))
        for i in seen:
            coverage[i] += 1
        if not shots or shots[-1]['visibleSlots'] != seen:
            shots.append(dict(visibleSlots=seen, samples=0))
        shots[-1]['samples'] += 1
    mid = frames[len(frames) // 2]
    l, t, r, b = mid['viewport'][:4]
    return dict(stage=item['row'] + 1, units=list(slots.values()), samples=len(frames),
                midpoint=dict(center=[(l+r)//2, (t+b)//2], width=r-l, slots=visible(mid, slots)),
                distinct=sum(n > 0 for n in coverage.values()), simultaneous=peak,
                perSlot=list(coverage.values()), sequence=shots, returnScale=samples[end]['axes'][0][6])


def report(label):
    case = session.case_path(session.RUNTIME_ROOT, PREFIX + label)
    state = read(case / 'state.json')
    require(state['status'] == 'exited' and state['exit_code'] == 0 and state['background_complete']
            and not state['guard_violations'] and not state['external_write_count']
            and state['original_save_check']['unchanged'] and state['original_base_check']['unchanged']
            and state['background']['ownForegroundSamples'] == 0
            and state['background']['mutedPlays'] == state['background']['plays'] > 0
            and state['game_files'] == state['game_files_after']
            and state['guard_cleanup_complete'] and state['owned_process_exit_confirmed']
            and state['manifest_sha256'] == session.file_record(case / 'manifest.json')['sha256'],
            'Incomplete or unverified case ' + label)
    stages = state['background_plan']['stages']
    samples = {s['slot']: [] for s in stages}
    with (case / 'events.jsonl').open('rb') as events:
        for line in events:
            if b'"background_stage_camera"' not in line:
                continue
            payload = json.loads(line)['message']['payload']
            if payload['type'] == 'background_stage_camera':
                samples[payload['slot']].append(payload)
    return dict(case=case.name, manifest=state['manifest_sha256'],
                exe=state['game_files']['BaldrSky.exe']['sha256'],
                mod05=state['game_files']['05ModBfe.pac']['sha256'],
                stages=[summarize(samples[s['slot']], s) for s in stages])


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('label')
    print(json.dumps(report(parser.parse_args().label), ensure_ascii=False, indent=2))
