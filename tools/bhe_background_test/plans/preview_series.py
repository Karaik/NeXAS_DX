"""Ordered normal equipment menus in one isolated process."""
import json
from time import monotonic

from bhe_background_test.plans.preview import PreviewEvidence, make_preview_plan


def checked_menu(menu):
    duration = menu.get('item_timeout_ms') if isinstance(menu, dict) else None
    if type(duration) is not int or duration % 1000:
        raise ValueError('Unexpected preview plan timeout')
    expected = make_preview_plan(menu.get('player_meka'), menu.get('weapon_ids'), duration // 1000,
                                 track_lingering='object_checks' in menu, check_columns=menu.get('check_columns', False),
                                 check_sets=menu.get('check_sets', False))
    if json.dumps(menu, sort_keys=True) != json.dumps(expected, sort_keys=True):
        raise ValueError('Unexpected preview plan')
    return expected


def make_series_plan(menus):
    """Rebuild each menu, including its allowlisted persistent-object checks."""
    if not isinstance(menus, (list, tuple)) or not menus:
        raise ValueError('Expected a non-empty ordered series of preview menus')
    checked = [checked_menu(menu) for menu in menus]
    if len({m['player_meka'] for m in checked}) != len(checked):
        raise ValueError('Duplicate preview actor')
    total = sum(m['timeout_ms'] for m in checked)
    if total > 2**53 - 1:
        raise ValueError('Preview series duration exceeds the controller clock range')
    return {'schema': 'nexas.bhe-background-preview-series/v1', 'mode': 'menu_preview', 'menus': checked,
            'timeout_ms': total, 'mute': True, 'no_activate': True}


class SeriesEvidence:
    """Never share a request, START, release or READY across a training return."""

    def __init__(self, plan):
        actual = make_series_plan(plan.get('menus'))
        if json.dumps(plan, sort_keys=True) != json.dumps(actual, sort_keys=True):
            raise ValueError('Unexpected preview series plan')
        self.menus = [PreviewEvidence(menu) for menu in actual['menus']]
        self.results = []
        for index, menu in enumerate(self.menus):
            for row in menu.results:
                row['menuIndex'] = index
                self.results.append(row)
        self.exits = []
        self.menu_exited = False
        self._exit_menu = None
        self._attempts = 0
        self._awaiting_input = False
        self._completion_deadline = None

    def interrupt(self, reason):
        if len(self.exits) < len(self.menus):
            self.menus[len(self.exits)].interrupt(reason)

    def check_deadline(self, now):
        if self.menu_exited:
            return
        if self._completion_deadline is not None:
            if now >= self._completion_deadline:
                raise TimeoutError('Missing preview series completion')
            return
        self.menus[len(self.exits)].check_deadline(now)

    def consume(self, event):
        kind = event.get('type', '')
        index = len(self.exits)
        if kind == 'background_complete':
            if (self.menu_exited or index != len(self.menus) or event.get('previewMenuExited') is not True
                    or event.get('menuExits') != self.exits):
                raise ValueError('Missing or inconsistent preview series exits')
            self.menu_exited = True
            return None
        if kind in ('gameplay_observer_error', 'actor_menu_range_alert', 'sou_menu_range_alert'):
            raise ValueError('Invalid observation during preview series: ' + kind)
        exit_input = kind == 'background_ui_input' and event.get('stage') == 'preview_leaving'
        if index == len(self.menus):
            if kind.startswith('background_preview_') or exit_input:
                raise ValueError('Extra menu event after final exit')
            return None
        menu = self.menus[index]
        if kind.startswith('background_preview_') or exit_input:
            if (type(event.get('menuIndex')) is not int or event['menuIndex'] != index
                    or event.get('meka') != menu.actor):
                raise ValueError('Unexpected preview menu identity')
        if kind == 'background_preview_exit_input':
            pointer = event.get('menu')
            if (self._awaiting_input or menu.index + 1 != len(menu.results) or menu.current is not None
                    or self._attempts >= 3 or event.get('attempt') != self._attempts + 1
                    or not isinstance(pointer, str) or not pointer.startswith('0x') or int(pointer, 16) <= 0
                    or (self._exit_menu is not None and pointer != self._exit_menu)):
                raise ValueError('Unexpected equipment exit attempt')
            self._exit_menu = pointer
            self._attempts += 1
            self._awaiting_input = True
            return None
        if exit_input:
            if not self._awaiting_input or event.get('edge') != 0x200 or event.get('held') != 0x200:
                raise ValueError('Expected an ordinary equipment B pulse')
            self._awaiting_input = False
            return None
        if kind == 'background_preview_menu_exit':
            expected = dict(menuIndex=index, meka=menu.actor, menu=self._exit_menu, attempts=self._attempts,
                            items=len(menu.results), trainingReady=True, previewMode=0, uiState=1)
            if (not self._attempts or self._awaiting_input
                    or json.dumps(event, sort_keys=True) != json.dumps(dict(type=kind, **expected), sort_keys=True)):
                raise ValueError('Missing normal equipment exit to training')
            # The legacy tracker may confirm the last persistent object only at
            # its own menu exit. Never use the next actor's START for that.
            menu.consume(dict(type='background_complete', previewMenuExited=True))
            if not menu.menu_exited or any(r['status'] not in ('passed', 'lingering') for r in menu.results):
                raise ValueError('Incomplete preview evidence before changing actors')
            self.exits.append(expected)
            self._attempts = 0
            self._exit_menu = None
            if len(self.exits) == len(self.menus):
                self._completion_deadline = monotonic() + 15
            return None
        if kind.startswith(('actor_', 'sou_')) or kind in ('gameplay_start', 'gameplay_release_or_cancel'):
            if event.get('menuIndex') != index or event.get('meka') != menu.actor:
                return None
        ack = menu.consume(event)
        if ack is None:
            return None
        if ack['status'] == 'failed':
            raise ValueError('Preview failed for actor %d: %s' % (menu.actor, menu.results[menu.index]['reason']))
        return dict(ack, menuIndex=index, meka=menu.actor)
