"""Pure state transitions for input protection, replay batches and status snapshots."""


def _running_snapshot(state):
    """Keep live series polling bounded. Final and interrupted states retain the full chains."""
    if state.get('status') != 'running' or 'menus' not in state.get('background_plan', {}):
        return state
    counts = {}
    last = None
    for row in state['menu_previews']:
        status = row['status']
        counts[status] = counts.get(status, 0) + 1
        if status != 'pending':
            last = row
    # The full plan is already in background-plan.json. Rewriting all START / READY
    # chains once a second during a long series would generate gigabytes of writes.
    snapshot = {key: state[key] for key in ('status', 'case', 'started_at', 'resumed_at', 'launcher_pid',
                                           'process', 'manifest_sha256', 'runtime_seconds', 'resource_budget',
                                           'background', 'external_write_count', 'guard_violations') if key in state}
    snapshot['preview_progress'] = {
        'total': len(state['menu_previews']), 'counts': counts,
        'last': {k: last[k] for k in ('meka', 'weapon', 'status')} if last else None,
    }
    return snapshot


def _record_guard_event(state, payload):
    """Return a fatal reason for the host, or count an already denied graphics probe."""
    kind = payload["type"]
    path = payload.get("path")
    # QueryDosDevice identified both names as graphics devices. The driver asks to open
    # the existing non-directory object synchronously, with read/write and attribute access.
    # NtCreateFile has already returned STATUS_ACCESS_DENIED for this request.
    if (kind == "guard_violation" and payload.get("api") == "NtCreateFile"
            and path in (r"\??\AmdLog", r"\??\NvAdminDevice")
            and payload.get("reason") == "write rejected: unresolved"
            and payload.get("disposition") == 1 and payload.get("options") == "0x60"
            and payload.get("access") == "0xc0100080"):
        counts = state.setdefault("denied_graphics_probes", {})
        counts[path] = counts.get(path, 0) + 1
        return None
    state["guard_violations"].append(payload)
    return kind


def _collected_combat_closed(snapshot, *, death=None):
    if not isinstance(snapshot, dict):
        raise ValueError('Missing replay combat snapshot')
    counters = (snapshot.get('tama'), snapshot.get('script'))
    actors = (snapshot.get('player'), snapshot.get('target'))
    removed = (death is not None and snapshot.get('targetPresent') is False and 'target' in snapshot
               and snapshot['target'] is None and snapshot.get('targetKoObservation') == death)
    if removed:
        actors = actors[:1]
    if (any(type(value) is not int or value < 0 for value in counters)
            or any(not isinstance(actor, dict) or type(actor.get('active')) is not int
                   or type(actor.get('control')) is not int for actor in actors)):
        raise ValueError('Missing replay combat snapshot fields')
    return not removed and counters == (0, 0) and all(actor['active'] == -1 and actor['control'] == 0 for actor in actors)


def apply_background_batch_event(state, payload, plan):
    """Check delivery and lifecycle receipts for each planned replay round."""
    if not plan or plan.get('mode') != 'replay_batch':
        return
    planned_rounds = plan['rounds']
    collect_all = plan.get('collect_all') is True
    rounds = state.setdefault('background_rounds', [])
    evidence = state.setdefault('background_round_evidence', {})
    kind = payload.get('type')
    if collect_all and kind == 'exception' and payload.get('exceptionType') == 'access-violation':
        raise ValueError('Replay collection stopped on access-violation')
    if kind == 'gameplay_observer_error':
        raise ValueError('Replay batch has an observer gap: ' + str(payload.get('error')))
    if kind == 'background_complete':
        if (not rounds or len(rounds) != len(planned_rounds) or payload.get('rounds') != rounds
                or state.get('background_batch_error') or not all(item.get('lifecycleExited') is True for item in rounds)):
            raise ValueError('Replay batch cannot complete before all planned rounds exit')
        all_closed = all(item.get('naturallyClosed') is True for item in rounds)
        if collect_all:
            state['all_rounds_naturally_closed'] = all_closed
        elif not all_closed:
            raise ValueError('Replay batch cannot complete before all planned rounds close')
        state['background_complete'] = True
        return
    number = payload.get('roundId')
    if number is None:
        return
    if type(number) is not int or not 1 <= number <= len(planned_rounds):
        raise ValueError('Unexpected replay round identity')
    item = planned_rounds[number - 1]
    key = str(number)
    identity = {'roundId': number, 'replaySlot': item['replay_slot'],
                'replaySha256': item['replay_sha256'], 'inputSha256': item['input_sha256'],
                'seedSha256': item['seed_sha256']}
    if kind == 'replay_round_armed':
        epoch = payload.get('epoch', {})
        if (number != len(rounds) + 1 or key in evidence
                or any(payload.get(name) != value for name, value in identity.items())
                or epoch.get('startCounter') != 0 or epoch.get('player') in (None, '0x0')
                or epoch.get('consumer') in (None, '0x0')):
            raise ValueError('Replay arm receipt does not match the next planned round')
        evidence[key] = {'armed': payload, 'events': 0, 'sealed': None}
    elif 'roundEventSeq' in payload:
        current = evidence.get(key)
        if (current is None or current['sealed'] is not None
                or type(payload['roundEventSeq']) is not int or payload['roundEventSeq'] != current['events'] + 1):
            raise ValueError('Replay round events are missing, duplicated, stale or out of order')
        current['events'] += 1
        if (collect_all and item.get('player_meka') in (121, 122) and item.get('enemy_cpu') == 0
                and kind in ('combat_damage', 'combat_reaction_applied') and payload.get('role') == 'enemy'
                and payload.get('meka') == item['enemy_meka'] and type(payload.get('hp')) is int
                and payload.get('actor') not in (None, '0x0') and payload.get('tick') == payload.get('replayReadTick')
                and payload.get('lastReplayConsumer') == current['armed']['epoch']['consumer']
                and type(payload.get('lastReplayFrame')) is int and 0 <= payload['lastReplayFrame'] < item['frames']):
            if payload['hp'] > 0:
                current.pop('knockout', None)
            elif (kind == 'combat_damage' and payload.get('damage', 0) > 0
                  and payload.get('hpAfter') == payload['hp']):
                current.setdefault('knockout', dict(actor=payload['actor'], meka=payload['meka'],
                                   frame=payload['lastReplayFrame'], hp=payload['hp'], seq=payload['roundEventSeq']))
    elif kind == 'replay_round_sealed':
        current = evidence.get(key)
        terminal = payload.get('terminal', {})
        epoch = payload.get('epoch', {})
        if (current is None or current['sealed'] is not None or payload.get('valid') is not True
                or any(payload.get(name) != value for name, value in identity.items())
                or epoch != current['armed']['epoch'] or payload.get('eventCount') != current['events']
                or payload.get('inputFrames') != item['frames'] or terminal.get('counter') != item['frames']
                or terminal.get('active') != 0 or terminal.get('player') != epoch.get('player')
                or terminal.get('consumer') != epoch.get('consumer')
                or abs((terminal.get('tick', -10000) - terminal.get('counter', 0))
                       - (epoch.get('startTick', 0) - epoch.get('startCounter', 0))) > 1):
            raise ValueError('Replay seal receipt does not match the delivered epoch')
        current['sealed'] = {name: value for name, value in payload.items() if name != 'type'}
    elif collect_all and kind == 'background_round_natural_end':
        current = evidence.get(key)
        natural_end = payload.get('naturalEnd')
        if (current is None or current['sealed'] is None or 'naturalEnd' in current
                or number != len(rounds) + 1 or payload.get('replaySlot') != item['replay_slot']
                or payload.get('observer') != current['sealed'] or payload.get('lifecycleExited') is not False
                or not isinstance(natural_end, dict) or payload.get('naturallyClosed') is not
                _collected_combat_closed(natural_end, death=current.get('knockout'))):
            raise ValueError('Natural end does not match the sealed replay round')
        current['naturalEnd'] = natural_end
    elif kind == 'background_round_complete':
        current = evidence.get(key)
        end = payload.get('naturalEnd', {})
        closed = (end.get('tama') == 0 and end.get('script') == 0
                  and all(isinstance(end.get(role), dict) and end[role].get('active') == -1 and end[role].get('control') == 0
                          for role in ('player', 'target')))
        if (number != len(rounds) + 1 or current is None or current['sealed'] is None
                or payload.get('replaySlot') != item['replay_slot']
                or payload.get('observer') != current['sealed'] or payload.get('lifecycleExited') is not True
                or payload.get('naturallyClosed') is not closed):
            raise ValueError('Replay round completion does not preserve its sealed natural end')
        if collect_all:
            exit_state = payload.get('exitState')
            if (current.get('naturalEnd') != end or not _collected_combat_closed(exit_state)
                    or exit_state.get('flagsExited') is not True or exit_state.get('trainingReady') is not True):
                raise ValueError('Replay exit cleanup or pre-exit natural-end evidence is missing or changed')
        rounds.append({name: value for name, value in payload.items() if name != 'type'})
