"""Summarize Tooru's passive battle-voice observations from selected case logs."""

import argparse
from collections import Counter
import json
from pathlib import Path


def voice_events(path):
    with path.open(encoding='utf-8') as stream:
        for line in stream:
            if 'background_voice_' in line:
                message = json.loads(line).get('message', {})
                if message.get('type') == 'send':
                    yield message['payload']


def summarize(clips, cases):
    files = {Path(c['audio']).stem: dict(afs=c['afs'], bank=c['bank'], audio=c['audio'],
                                        loaded=0, plays=0, failed=0, status='unverified') for c in clips}
    unexpected, unmatched, diagnostics = set(), 0, 0
    requests, rejected = Counter(), 0
    for case, events in cases:
        samples = set()
        for event in events:
            kind = event['type']
            if kind == 'background_voice_diagnostic_error':
                diagnostics += 1
            if kind == 'background_voice_gate' and event['phase'] == 'leave' and not event['originalAL']:
                rejected += 1
            if kind == 'background_voice_request' and event['phase'] == 'enter':
                requests[event['source']] += 1
            if kind not in ('background_voice_clip', 'background_voice_audio'):
                continue
            name = event.get('fileName')
            if name not in files:
                unexpected.add(name or '<missing>')
                continue
            clip = files[name]
            key = (event['playSeq'], event.get('sample'), event['group'], event['voiceNo'], name)
            if kind == 'background_voice_clip':
                if event['loaded']:
                    samples.add(key)
                    clip['loaded'] += 1
            elif key not in samples:
                unmatched += 1
            elif event['hresult'] >= 0 and event['volume'] == -10000:
                clip['plays'] += 1
                clip.setdefault('first', dict(case=case, tick=event.get('tick'), roundId=event.get('roundId'),
                                              playSeq=event['playSeq'], group=event['group'], voiceNo=event['voiceNo'],
                                              skill=(event.get('actor') or {}).get('skill'),
                                              association=event.get('association', 'actor'), hresult=event['hresult']))
            else:
                clip['failed'] += 1
    for clip in files.values():
        if clip['plays']:
            clip['status'] = 'muted_play'
        elif clip['failed']:
            clip['status'] = 'failed'
        elif clip['loaded']:
            clip['status'] = 'loaded_only'
    return dict(clips=list(files.values()), requests=dict(requests), gateRejections=rejected,
                unexpectedFiles=sorted(unexpected), unmatchedAudio=unmatched, diagnostics=diagnostics)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('logs', type=Path, nargs='+', help='events.jsonl for each selected case')
    args = parser.parse_args()
    root = Path(__file__).resolve().parents[2]
    index = root / 'src/main/resources/game/bfe/ps2/voice-index.json'
    clips = json.loads(index.read_text(encoding='utf-8'))['clips']
    story = root / 'target/bfe-tmp/story/story-voice-index.json'
    if story.is_file():
        clips.extend(dict(afs=None, bank=clip['scene'], audio=clip['audio'])
                     for clip in json.loads(story.read_bytes())['clips'] if clip['ordinal'] is not None)
    report = summarize(clips, ((log.parent.name, voice_events(log)) for log in args.logs))
    print(json.dumps(report, indent=2))
