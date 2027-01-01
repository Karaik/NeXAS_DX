"""Cross-check a complete 156-row NIGHTMARE campaign from isolated, idle Kou runs.

This reads native events. It does not launch a game, apply scores or update saves.
"""
import argparse
from contextlib import ExitStack
import hashlib
import json
from pathlib import Path
from statistics import median
import struct
import sys

TOOLS = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(TOOLS))
sys.path.insert(0, str(TOOLS / 'bfe_delivery'))
from bhe_background_test.stage import PREFIX, WORK, checked_plan, load_plan, read, require, session
from bhe_background_test.stage_report import summarize_result
import migrate_roster as config
from nightmare_assets import music_rows
from pac import Archive

ROOT = TOOLS.parent
PROJECT = ROOT / 'src/main/resources/stage/nightmare.json'
OLD = ROOT / 'src/test/resources/bhe-runtime-evidence-nx1/rating-evidence.json'
COLUMNS = ['stage', 'rank', 'map', 'bgm', 'openingUnits', 'actualHp', 'reserves', 'attackProfiles',
           'openingStarts', 'firstAttack', 'firstDamage', 'lossAt240', 'lossAt600', 'survival',
           'exitDelay', 'radar', 'stream', 'peakDeployed', 'refills', 'summons']

# Measured DX profile slots, independent of the Java emitter. The PS2 table
# follows HELL_EX, not LIGHT or DEFAULT. Verify row order as well as actor IDs.
DX_PROFILES = {180: [2, 1, 3, 2, 3], 194: [2, 1, 3, 2], 200: [0, 0, 1, 0]}
PS2_OPENINGS = {
    213: (510, 122, [3, 13, 120, 11], [4, 3, 3, 5], [14]),
    217: (511, 120, [124], [3], []),
    229: (512, 124, [125, 122], [3, 3], []),
    230: (513, 124, [121, 122], [3, 3], []),
    # V3 #111 keeps the donor defaults for Ren and Tooru, plus PS2 Yuki on Hiyori.
    235: (509, 115, [122, 114, 125], [0, 0, 3], []),
}
LEGACY_235 = (509, 115, [114, 122, 125], [3, 3, 3], [])


def group(rows):
    require(rows, 'Empty comparison set')
    life = [r['survival'] for r in rows]
    return dict(n=len(rows), medianSurvival=median(life), fastestKo=min(life), longestSurvival=max(life),
                medianLossAt240=median(r['lossAt240'] for r in rows),
                medianLossAt600=median(r['lossAt600'] for r in rows), within600=sum(t <= 600 for t in life))


def check_fight(spec, plan, result, music, damage):
    number = spec['slot'] + 100
    require(not result.get("waveTrial") and not result.get("upgrade"), f"Non-idle trial in pressure data {number}")
    summary = summarize_result(plan, result)
    initial = sorted((a for a in result['initial'] if a['team'] == 2), key=lambda a: a['slot'])
    require(summary['menuNumber'] == number and result['menu']['count'] == 256
            and summary['initialHp'] == 2000 and summary['player'] == 0 and summary['endHp'] == 0
            and len(initial) == len(spec['opening']) and summary['deathCounter'] is not None
            and summary['exitCounter'] is not None, f'Incomplete idle battle {number}')
    first = result['firstCounter']
    life = summary['deathCounter'] - first
    attack = summary['firstEnemyAttack'] - first
    times = [d['counter'] for d in damage if d.get('victim', {}).get('team') == 1 and d['damage'] > 0]
    hurt = min([result['firstDamageCounter'], *times]) - first
    require(not result.get('beforeControl') and attack >= 60 and hurt >= 60,
            f'Opening grace failed {number}: {attack}, {hurt}')
    require(result['enemyStarts'] > 0 and life >= hurt, f'Invalid combat timeline {number}')
    exit_delay = summary['exitCounter'] - summary['deathCounter']
    require(exit_delay >= 0, f'Invalid KO timeline {number}')
    current = result.get('music') or {}
    stem, _, loop, _ = music[spec['bgm']]
    require(current.get('cue') == current.get('playerCue') == spec['bgm'] and current.get('length') == len(music)
            and current.get('file') == stem and current.get('stream') and current.get('loop') == loop,
            f'Music was not confirmed at {number}: {current}')
    radar = bool((summary.get('radar') or {}).get('visible'))
    if 372 <= spec['mapId'] < 509:
        require(radar, f'Missing BHE radar {number}')
    key = {a['slot']: a for a in result['activity']}
    opening = [a['meka'] for a in initial]
    count = len(opening)
    reserve = [a['mekaId'] for w in spec['waves'] for a in w['enemies']]
    require([a['meka'] for a in result['reserves']] == reserve, f'Reserve order {number}')
    expected_queue = [(wave['remaining'], wave['delay']) if idx == 0 else (99, 0)
                      for wave in spec['waves'] for idx, _ in enumerate(wave['enemies'])]
    require([(q['slot'], q['remaining'], q['delay'], q['accepted']) for q in result['queue']]
            == [(n + 100, left, delay, True) for n, (left, delay) in enumerate(expected_queue)],
            f'Native queue differs at {number}')
    profiles = [key[a['slot']]['profile'] for a in initial]
    starts = [key[a['slot']]['starts'] for a in initial]
    if number in DX_PROFILES:
        require(profiles == DX_PROFILES[number], f'Unexpected DX Nightmare AI at {number}')
    elif number not in PS2_OPENINGS:
        require(all(p > 0 for p in profiles), f'Original profile in elite stage {number}')
    waves = result.get('nightmareWaves')
    if number > 200:
        require(spec['level'] == 101 and waves and not waves['violations'] and waves['peakActive'] == count
                and waves['peakCounted'] <= 4 and (not reserve or waves['queueTicks'] > 0) and waves['frames'] > 0,
                f'Wave check failed at {number}: {waves}')
        if number in PS2_OPENINGS:
            expected = PS2_OPENINGS[number]
            if number == 235 and [e['mekaId'] for e in spec['opening']] == LEGACY_235[2]:
                expected = LEGACY_235
            require((spec['mapId'], spec['bgm'], opening, profiles, reserve) == expected,
                    f'Wrong PS2 map, cue, formation or profile at {number}')
            require(not radar and len(waves['refills']) <= len(reserve), f'Unexpected radar or refill at {number}')
        else:
            require(count == len(reserve) == 4 and len(set(opening + reserve)) == 8,
                    f'Unexpected extreme formation {number}')
        minimum = 1 if number in PS2_OPENINGS else 9000
        require(all(actual['hp'] == expected['health'] * 10 >= minimum
                    for actual, expected in zip(initial, spec['opening'], strict=True)), f'Enemy HP mismatch at {number}')

    def loss(frame):
        if life <= frame:
            return 2000
        # The sampler emits a point every 120 frames. Lethal hits before a
        # point count as zero HP, not as missing observations.
        hp = result.get('hpAt' + str(frame))
        if hp is None:
            hp = result['observedHp'].get(first + frame)
        require(hp is not None and 0 <= hp <= 2000, f'Missing HP at {number} + {frame}')
        return 2000 - hp

    return [number, spec['level'], spec['mapId'], spec['bgm'], opening, [a['hp'] for a in initial], reserve,
            profiles, starts, attack, hurt, loss(240), loss(600), life, exit_delay, radar, current['stream'],
            waves['peakActive'] if waves else None, len(waves['refills']) if waves else len(summary['arrived']),
            summary['summons']]


def read_results(case):
    hp = {}
    damage = []
    with session.check_no_links(case / 'events.jsonl').open(encoding='utf-8') as stream:
        for line in stream:
            e = json.loads(line).get('message', {}).get('payload') or {}
            kind = e.get('type')
            require(not (kind == 'exception' and e.get('exceptionType') == 'access-violation')
                    and kind not in ('guard_violation', 'background_error', 'nightmare_wave_violation'),
                    f'Unexpected event: {case.name} {kind}')
            if kind == 'background_stage_sample':
                player = [a for a in e['actors'] if a['slot'] == 0 and a['team'] == 1]
                if player:
                    hp[e['counter']] = player[0]['hp']
            elif kind == 'background_stage_damage':
                damage.append(e)
            elif kind == 'background_stage_result':
                yield dict(e['result'], observedHp=hp), damage
                hp, damage = {}, []


def check_history(before, after, numbers, maps):
    # 452F30 persists 127 variable equipment records. Each has the current
    # equipment, twenty presets, then two vectors of 256 unsigned words.
    # An idle loss adds one attempt but no clear. Compare the whole vector,
    # including the previous campaign and the final addressable word (#256).
    a, b = (config.equipment_start(data, 127) for data in (before, after))
    scores = struct.Struct('<512H')
    for actor in range(127):
        old = a + actor * config.RECORD
        new = b + actor * config.RECORD
        for offset in config.PRESETS:
            require(config.GEAR.unpack_from(before, old + offset) == config.GEAR.unpack_from(after, new + offset),
                    f'Unexpected equipment change at actor {actor}')
        expected = list(scores.unpack_from(before, old + 0x1084))
        if actor == 0:
            for number in numbers:
                expected[256 + number - 1] += 1
        require(tuple(expected) == scores.unpack_from(after, new + 0x1084),
                f'Unexpected clear or attempt vector at actor {actor}')
    width, count = 80, 514
    marker = struct.pack('<I', count * width)
    header = after.find(marker, config.STATS, b)
    require(header >= 0 and header + 4 + 5 * width * count <= b
            and after.find(marker, header + 4, b) == -1, 'Expected one 514-map statistics header')
    previous = config.integer(before, header)
    require(previous in (372 * width, 509 * width, 514 * width)
            and b - a == 5 * (count * width - previous), 'Unexpected change to map statistics layout')
    # The third DWORD of each 80-byte row records use. Ordinary Hell is bank 3.
    start = header + 4 + 3 * count * width
    for area in maps:
        require(config.integer(after, start + area * width + 8) > 0, f'No saved Hell activity on map {area}')
    return dict(previousMaps=previous // width, savedMaps=count, gearRows=127 * len(config.PRESETS),
                newAttempts=len(numbers), unchangedClears=True, hellMapRows=len(set(maps)))


def saved_history(folder, manifest, plan):
    seed = session.check_no_links(Path(manifest['seed_source']) / 'Config.dat')
    saved = session.check_no_links(folder / 'docs' / session.SAVE_SUFFIX / 'Config.dat')
    require(seed.is_relative_to(ROOT / 'target') and session.file_record(seed) == manifest['save_seed_files']['Config.dat'],
            'Use an unchanged, independent test configuration')
    before, after = [config.unpack_config(p.read_bytes())[1] for p in (seed, saved)]
    return check_history(before, after, [s['row'] + 1 for s in plan['stages']],
                         [s['mapId'] for s in plan['stages']])


def icon_builds(program, original):
    """Only the final 32x32 icon pixels may differ between measured executables.

    Old sessions keep their own verbatim inventory and hashes. Re-inserting
    the old icon in memory must reproduce the known pre-icon EXE byte for byte.
    No archive differences or other resource or instruction edits are accepted.
    """
    from bhe_runtime_observer import PAGED_NEKO_EXE_SHA256, NIGHTMARE_PRE_ICON_SHA256
    start, end = 0x471480 + 40, 0x472528
    require(len(original) >= end and hashlib.sha256(program).hexdigest() == PAGED_NEKO_EXE_SHA256,
            'Expected the verified final icon build')
    previous = program[:start] + original[start:end] + program[end:]
    require(hashlib.sha256(previous).hexdigest() == NIGHTMARE_PRE_ICON_SHA256 and previous != program,
            'The old executable differs outside the project icon')
    return {sha: dict(size=len(program), sha256=sha) for sha in (NIGHTMARE_PRE_ICON_SHA256, PAGED_NEKO_EXE_SHA256)}


def collect(labels, *, partial=False, icon_exe=None):
    stages = {s['slot']: s for s in read(PROJECT)['stages']}
    results = {}
    files = None
    music = None
    sessions = []
    variants = None
    if icon_exe is not None:
        icon_exe = session.check_no_links(icon_exe)
        require(icon_exe.name == 'BaldrSky.exe' and icon_exe.is_relative_to(ROOT / 'target'),
                'Use the actual staged or installed game executable')
        variants = icon_builds(icon_exe.read_bytes(), (ROOT / 'src/main/resources/bsdx_game/BaldrSky.exe').read_bytes())
    reference = read(OLD)
    baseline = reference['stages']
    require(reference['player'] == 0 and reference['playerInput'] == 'idle' and reference['initialHp'] == 2000
            and len(baseline) == 50, 'Incompatible historical baseline')
    for label in labels:
        folder = session.case_path(session.RUNTIME_ROOT, PREFIX + label)
        state = read(folder / 'state.json')
        manifest = read(folder / 'manifest.json')
        plan = checked_plan(read(folder / 'background-plan.json'))
        slots = [s['slot'] for s in plan['stages']]
        bg = state.get('background') or {}
        cap = state.get('resource_budget') or {}
        require(plan == state['background_plan'] == load_plan(PROJECT, slots, 0, [0] * len(slots), 100)
                and state['status'] == 'exited' and state['exit_code'] == 0 and state['background_complete']
                and state['guard_cleanup_complete'] and state['owned_process_exit_confirmed']
                and state['original_save_check']['unchanged'] and state['original_base_check']['unchanged']
                and all(state['source_files_check'].values()) and state['external_write_count'] == 0
                and not state['guard_violations'] and not state['cleanup_pending']
                and bg['ownForegroundSamples'] == 0 and bg['foregroundSamples'] > 0
                and cap['jobVerified'] and not cap['desktopAlarm'] and bg['mutedPlays'] == bg['plays'] > 0
                and session.game_copies_reclaimed(folder, state)
                and session.file_record(folder / 'manifest.json')['sha256'] == state['manifest_sha256'],
                f'Incomplete session or protection audit: {label}')
        observed = state['game_files']
        require(manifest['game_files'] == state['game_files_after'] == observed, f'Game changed during {label}')
        exe = observed['BaldrSky.exe']
        if variants:
            require(exe == variants.get(exe['sha256']), f'Unrecognized program in {label}')
        if files is not None:
            expected = {**files, 'BaldrSky.exe': exe} if variants else files
            require(observed == expected, f'Game differs between sessions at {label}')
        files = observed
        if music is None:
            candidate, = [Path(p) for p in manifest['pac_sources'] if Path(p).name == '05ModBfe.pac']
            if not candidate.is_file():
                candidate = ROOT / 'target/bhe-user-playable/game/05ModBfe.pac'
            require(session.file_record(candidate) == files['05ModBfe.pac'], 'Different campaign media')
            with ExitStack() as stack:
                music = list(music_rows(Archive(candidate, stack).read('bgm.dat')))
        for item, (result, damage) in zip(plan['stages'], read_results(folder), strict=True):
            slot = item['slot']
            require(slot not in results and slot == result['slot'], f'Duplicate or missing slot {slot}')
            results[slot] = check_fight(stages[slot], item, result, music, damage)
        sessions.append(dict(case=folder.name, manifest=state['manifest_sha256'], observed=len(slots), exe=exe['sha256'],
                             history=saved_history(folder, manifest, plan),
                             peakCommitMiB=cap['peakJobCommitMiB'], maxDwmFlushMs=cap['maxDwmFlushMs'],
                             muted=bg['mutedPlays'], foreground=bg['ownForegroundSamples'],
                             externalWrites=state['external_write_count']))
    require(results and (partial or results.keys() == stages.keys()), f'Missing slots: {sorted(stages.keys()-results.keys())}')
    if variants:
        final_exe = session.file_record(icon_exe)
        require(final_exe == variants.get(final_exe['sha256']) and any(s['exe'] == final_exe['sha256'] for s in sessions),
                'At least one actual session with the final icon is required')
        files = {**files, 'BaldrSky.exe': final_exe}
    rows = [results[n] for n in sorted(results)]
    metrics = [dict(zip(COLUMNS, line, strict=True)) for line in rows]
    pressure = [dict(survival=trial['survival'], lossAt240=trial['damage240'], lossAt600=trial['damage600'])
                for entry in baseline for trial in entry['trials']]
    groups = dict(previousOverdrive=group(pressure))
    for label, lo, hi in [('mirrors', 101, 200), ('infinity', 201, 256)]:
        subset = [r for r in metrics if lo <= r['stage'] <= hi]
        if subset:
            groups[label] = group(subset)
    return dict(scope='One idle Kou trial per listed stage at 2000 HP with the paid bonuses off. '
                      'The reference is the earlier 50-stage OVERDRIVE campaign under the same idle input. '
                      'Survival and HP loss describe pressure, not a human win rate. Time is counted from player control.',
                files={name: files[name]['sha256'] for name in
                       ('BaldrSky.exe','Config.pac','01ModBhe.pac','02ModBhe.pac','03ModBfe.pac','05ModBfe.pac')},
                projectSha256=hashlib.sha256(PROJECT.read_bytes()).hexdigest(),
                referenceSha256=hashlib.sha256(OLD.read_bytes()).hexdigest(),
                executableCoverage={sha: sum(s['observed'] for s in sessions if s['exe'] == sha)
                                    for sha in sorted({s['exe'] for s in sessions})},
                comparison=groups, coverage=dict(rows=len(rows), uniqueMaps=len({r['map'] for r in metrics}),
                uniqueOpeningCues=len({r['bgm'] for r in metrics}),
                bfeTracks=sorted({r['bgm'] for r in metrics if r['bgm'] >= 115}),
                bfeMaps=sorted({r['map'] for r in metrics if r['map'] >= 509}),
                openingEnemies=sum(len(r['openingUnits']) for r in metrics),
                openingStarts=sum(sum(r['openingStarts']) for r in metrics),
                fastestStart=min(r['firstAttack'] for r in metrics), fastestDamage=min(r['firstDamage'] for r in metrics),
                streams=sum(r['stream'] for r in metrics), radar=sum(r['radar'] for r in metrics),
                queued=sum(len(r['reserves']) for r in metrics), observedArrivals=sum(r['refills'] for r in metrics),
                summonedDecoys=sum(len(r['summons']) for r in metrics)),
                sessions=sessions, columns=COLUMNS, rows=rows)


if __name__ == '__main__':
    args = argparse.ArgumentParser(description=__doc__)
    args.add_argument('--labels', nargs='+', required=True)
    args.add_argument('--partial', action='store_true', help='Inspect a subset without producing a full acceptance file')
    args.add_argument('--icon-exe', type=Path, help='Verify both known icon variants against this final executable')
    options = args.parse_args()
    report = collect(options.labels, partial=options.partial, icon_exe=options.icon_exe)
    if not options.partial:
        path = session.check_no_links(WORK / 'nightmare-runtime.json')
        session.write_json(path, report)
    print(json.dumps({key: report[key] for key in ('comparison','coverage')}))
