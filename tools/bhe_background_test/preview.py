"""Correlate the planned actor's equipment menu with the existing passive observer."""
from time import monotonic

from bhe_background_test import EQUIPMENT_SLOTS
from bhe_runtime_observer import require_menu_actor


def make_preview_plan(actor, weapons, item_timeout_seconds=240):
    require_menu_actor(actor)
    if (not isinstance(weapons, (list, tuple)) or not 1 <= len(weapons) <= 153
            or any(type(weapon) is not int or not 0 <= weapon <= 152 for weapon in weapons)
            or len(set(weapons)) != len(weapons)):
        raise ValueError('Expected distinct menu weapon IDs in 0..152')
    if actor in EQUIPMENT_SLOTS:
        normal, fc, initializer = EQUIPMENT_SLOTS[actor]
        if not set(weapons) <= normal | fc | {initializer}:
            raise ValueError(f'Unexpected menu preview weapon for actor {actor}')
    if type(item_timeout_seconds) is not int or item_timeout_seconds <= 0:
        raise ValueError('Item timeout must be a positive whole number of seconds')
    duration = item_timeout_seconds * 1000
    total = 120000 + len(weapons) * (duration + 5000)
    if total > 2**53 - 1:
        raise ValueError('Menu preview duration exceeds the controller clock range')
    return {'schema': 'nexas.bhe-background-preview/v1', 'mode': 'menu_preview', 'player_meka': actor,
            'weapon_ids': list(weapons), 'variant': 0, 'item_timeout_ms': duration,
            'timeout_ms': total, 'mute': True, 'no_activate': True}


def _pointer(value):
    return isinstance(value, str) and value.startswith('0x') and int(value, 16) > 0


class PreviewEvidence:
    """The host alone acknowledges a target. The menu waits with its focus held."""

    def __init__(self, plan):
        self.actor = plan['player_meka']
        self.menu_prefix = 'sou_' if self.actor == 113 else 'actor_'
        self.item_seconds = plan['item_timeout_ms'] / 1000
        self.deadline = None
        self.menu_exited = False
        self.results = [{'index': i, 'weapon': weapon, 'meka': self.actor, 'variant': 0,
                         'status': 'pending', 'chain': {}} for i, weapon in enumerate(plan['weapon_ids'])]
        self.index = -1
        self.latest_request = 0
        self.current = None
        self.last_start = None

    def _finish(self, status, reason=None):
        row = self.current
        row['status'] = status
        if reason is not None:
            row['reason'] = reason
        self.current = None
        self.deadline = monotonic() + 120
        return {'index': row['index'], 'weapon': row['weapon'], 'status': status}

    def _same_target(self, event):
        return (event.get('index'), event.get('weapon'), event.get('meka')) == (
            self.index, self.results[self.index]['weapon'], self.actor)

    def interrupt(self, reason):
        if self.current is not None:
            self._finish('interrupted', reason)

    def check_deadline(self, now):
        if self.menu_exited:
            return
        if self.deadline is None:
            self.deadline = now + 120
        if now >= self.deadline:
            reason = 'Menu controller unresponsive at item or navigation deadline'
            self.interrupt(reason)
            raise TimeoutError(reason)

    def consume(self, event):
        kind = event.get('type')
        if isinstance(kind, str) and kind.startswith(('sou_', 'actor_')):
            # Historical Sou request/match/candidate records carried actor 113
            # in the observer gate. All other characters require explicit IDs.
            actual_meka = event.get('meka', 113 if self.actor == 113 else None)
            if not kind.startswith(self.menu_prefix) or actual_meka != self.actor:
                return None
        if kind == 'exception' and event.get('exceptionType') in (
                'access-violation', 'illegal-instruction', 'stack-overflow', 'abort'):
            reason = 'Native exception during menu preview: ' + event['exceptionType']
            if self.current is not None:
                self._finish('failed', reason)
            raise ValueError(reason)
        if kind == 'background_complete' and event.get('previewMenuExited') is not True:
            raise ValueError('Missing normal preview menu exit')
        if kind == 'background_preview_begin':
            self.index += 1
            if self.current is not None or self.index >= len(self.results) or not self._same_target(event):
                raise ValueError('Unexpected or overlapping menu preview item')
            self.current = self.results[self.index]
            self.current.update(status='locating', selected=False)
            # A live UI will report its own item timeout first and can continue.
            # If the game thread freezes, the host still bounds this one item.
            self.deadline = monotonic() + self.item_seconds + 10
            self.last_start = None
            return None
        row = self.current
        request_is_new = False
        if kind == self.menu_prefix + 'menu_request' and type(event.get('requestSeq')) is int:
            request_is_new = event['requestSeq'] > self.latest_request
            self.latest_request = max(event['requestSeq'], self.latest_request)
        if row is None:
            if kind == 'background_complete' and self.index + 1 != len(self.results):
                raise ValueError('Menu preview ended before all planned items')
            if kind == 'background_complete':
                self.menu_exited = True
            return None
        if kind == 'background_complete':
            raise ValueError('Menu preview ended with an active item')
        if isinstance(kind, str) and kind.startswith('background_preview_'):
            if not self._same_target(event):
                raise ValueError('Menu preview controller item identity changed')
            if kind == 'background_preview_missed':
                return self._finish('failed', str(event['reason']))
            if kind in ('background_preview_focus', 'background_preview_selected'):
                focus = {key: event[key] for key in ('command', 'descriptor', 'preview', 'variant')}
                if not (374 <= focus['command'] <= 433 and focus['variant'] == 0
                        and _pointer(focus['descriptor']) and _pointer(focus['preview'])):
                    raise ValueError('Invalid menu button or preview descriptor')
                if kind == 'background_preview_focus' and row['status'] == 'locating':
                    row.update(status='waiting', focus=focus)
                elif kind == 'background_preview_selected' and row.get('focus') == focus and not row['selected']:
                    row['selected'] = True
                else:
                    raise ValueError('Duplicate or mismatched preview focus')
        if row['status'] != 'waiting':
            return None
        chain, weapon, focus = row['chain'], row['weapon'], row['focus']
        if kind in ('gameplay_observer_error', self.menu_prefix + 'menu_range_alert'):
            return self._finish('failed', kind + ': ' + str(event.get('error', event.get('weapon'))))
        if kind == 'exception':
            row['exceptionCount'] = row.get('exceptionCount', 0) + 1
        if kind == self.menu_prefix + 'menu_request' and request_is_new:
            if 'request' in chain and 'ready' not in chain:
                return self._finish('failed', 'Native request replaced before READY')
            if (not chain and event.get('weapon') == weapon and event.get('variant') == 0
                    and event.get('descriptor') == focus['descriptor'] and event.get('preview') == focus['preview']):
                chain['request'] = event
        request = chain.get('request')
        if request and event.get('requestSeq') == request['requestSeq']:
            if kind == self.menu_prefix + 'menu_superseded' and 'ready' not in chain:
                return self._finish('failed', kind)
            if type(event.get('tick')) is int and event['tick'] >= request['tick']:
                self._observe(chain, kind, event, weapon)
        if row['selected'] and 'ready' in chain:
            return self._finish('passed')
        return None

    def _observe(self, chain, kind, event, weapon):
        if kind == 'gameplay_start' and (event.get('meka'), event.get('weapon'), event.get('previewMode')) == (
                self.actor, weapon, 1) and _pointer(event.get('actor')) and type(event.get('startSeq')) is int:
            self.last_start = event
        elif kind == self.menu_prefix + 'menu_matched_start' and self.last_start:
            start = self.last_start
            if (event.get('weapon'), event.get('variant'), event.get('actor'), event.get('startSeq'),
                    event['tick']) == (weapon, 0, start['actor'], start['startSeq'], start['tick']):
                chain.update(start=start, match=event)
                chain.pop('candidate', None)
        elif kind == self.menu_prefix + 'ready_candidate' and 'match' in chain:
            if (event.get('requestedWeapon'), event.get('actualWeapon'), event.get('actor'),
                    event.get('playerActive'), event.get('enemyActive'), event.get('tama'), event.get('script')) == (
                    weapon, weapon, chain['match']['actor'], -1, -1, 0, 0) and _pointer(event.get('enemy')):
                if event['tick'] >= chain['match']['tick']:
                    chain['candidate'] = event
        elif kind == self.menu_prefix + 'menu_ready' and 'candidate' in chain:
            candidate = chain['candidate']
            if (event.get('weapon'), event.get('variant'), event.get('meka'), event.get('startSeq'),
                    event.get('actor'), event.get('enemy'), event.get('active'), event.get('enemyActive'),
                    event.get('tama'), event.get('script'), event['tick']) == (
                    weapon, 0, self.actor, chain['match']['startSeq'], candidate['actor'], candidate['enemy'],
                    -1, -1, 0, 0, candidate['tick']):
                chain['ready'] = event
