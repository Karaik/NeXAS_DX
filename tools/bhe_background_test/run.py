"""Prepare/run one muted native replay test, with all writes confined to the repository."""
import sys
sys.dont_write_bytecode = True
from pathlib import Path
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

import argparse
import json
from bhe_background_test import HELL_ACTORS, MENU_ACTORS
from bhe_background_test.controller import (make_plan, make_batch_plan, make_template_plan, make_templates_plan,
                                            make_hell_plan, validate_template, validate_hell_record,
                                            summarize_hell_scenario, HELL_SCENARIOS)
from bhe_background_test.plans.preview import make_preview_plan
from bhe_runtime_session import (PROJECT_ROOT, RUNTIME_ROOT, case_path, check_no_links,
                                 launch_case, prepare_case, run_cli, write_json)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    modes = parser.add_subparsers(dest='mode', required=True)
    prepare = modes.add_parser('prepare')
    prepare.add_argument('--case', required=True)
    prepare.add_argument('--from-case', required=True)
    prepare.add_argument('--replay', required=True, type=int)
    template = modes.add_parser('prepare-template', help='Prepare normal UI creation of one actor/loadout replay')
    template.add_argument('--case', required=True)
    template.add_argument('--from-case', required=True)
    template.add_argument('--actor', type=int, choices=MENU_ACTORS, default=109, help='Actor ID (default: Naoto 109)')
    template.add_argument('--replay', type=int, default=23, help='Empty Replay001..100 slot (default: 23)')
    template.add_argument('--equipment', type=int, nargs=14, metavar='ID',
                          help='All 14 equipment IDs (-1..255, validated per actor); required for actors other than 109')
    template.add_argument('--enemy', type=int, help='Select this enemy Meka ID using the normal training menu')
    template.add_argument('--enemy-cpu', type=int, choices=range(4), help='Select training action 0..3 (3 enables enemy AI)')
    templates = modes.add_parser('prepare-templates', help='Create several normal UI templates in one game launch')
    templates.add_argument('--case', required=True)
    templates.add_argument('--from-case', required=True)
    templates.add_argument('--plan', type=Path, required=True, help='Repository JSON array of actor/equipment/replay requests')
    batch = modes.add_parser('prepare-batch', help='Prepare 2 to 100 existing replay slots for one game launch')
    batch.add_argument('--case', required=True)
    batch.add_argument('--compact', action='store_true',
                       help='Poll bound player identity without collecting an unused full actor snapshot each frame')
    batch.add_argument('--collect-all', action='store_true', help='Continue after verified exit cleanup when natural state remains open')
    batch.add_argument('--from-case', required=True)
    batch.add_argument('--replay', type=int, nargs='+', required=True, metavar='SLOT')
    hell = modes.add_parser('prepare-hell', help='Prepare a verified normal Hell scene and native recording')
    hell.add_argument('--case', required=True)
    hell.add_argument('--from-case', required=True)
    hell.add_argument('--replay', type=int, default=3, help='Empty HellReplay001..100 output slot (default: 3)')
    hell.add_argument('--actor', type=int, choices=HELL_ACTORS, default=113,
                      help='BFE actors require snow-pair and explicit equipment (default: Sou 113)')
    hell.add_argument('--scenario', choices=HELL_SCENARIOS, default='hell554',
                      help='Keep Hell554 by default; snow-pair selects row2, snow-group selects row1')
    hell.add_argument('--equipment', type=int, nargs=14, metavar='ID',
                      help='Optional complete row2 loadout; observe the weapon in Dash A (slot9)')
    preview = modes.add_parser('prepare-preview', help="Visit one actor's weapon previews in the normal equipment menu")
    preview.add_argument('--case', required=True)
    preview.add_argument('--from-case', required=True)
    preview.add_argument('--actor', type=int, choices=MENU_ACTORS, required=True, help='Actor ID')
    preview.add_argument('--weapons', type=int, nargs='+', required=True, metavar='ID')
    preview.add_argument('--item-timeout', type=int, default=240, metavar='SECONDS',
                         help='Maximum wall time per menu item (default: 240 seconds)')
    for preparation in (prepare, template, templates, batch, hell, preview):
        preparation.add_argument('--exe', type=Path, help='Use this verified build EXE instead of the source case EXE')
        preparation.add_argument('--pac', type=Path, action='append', help='Use this build PAC; repeat for multiple PAC files')
    run = modes.add_parser('run')
    run.add_argument('--case', required=True)
    args = parser.parse_args()
    case = case_path(RUNTIME_ROOT, args.case)
    if not args.case.startswith('frida-background-'):
        raise ValueError('Dedicated cases must start with frida-background-')
    if args.mode in ('prepare', 'prepare-template', 'prepare-templates', 'prepare-batch', 'prepare-hell', 'prepare-preview'):
        source = case_path(RUNTIME_ROOT, args.from_case)
        manifest = json.loads((source / 'manifest.json').read_text(encoding='utf-8'))
        save = source / 'docs/GIGA/BALDRSKY_DIVEX/Save'
        if args.mode == 'prepare-preview':
            plan = make_preview_plan(args.actor, args.weapons, args.item_timeout)
        elif args.mode == 'prepare-hell':
            plan = make_hell_plan(save, args.replay, scenario=args.scenario, equipment_ids=args.equipment,
                                  player_meka=args.actor)
        elif args.mode == 'prepare-templates':
            spec = check_no_links(args.plan)
            if not spec.is_relative_to(PROJECT_ROOT):
                raise ValueError('Template batch input must be a file in this repository')
            plan = make_templates_plan(save, json.loads(spec.read_text(encoding='utf-8')))
        elif args.mode == 'prepare-batch':
            compact = list(range(1, len(args.replay) + 1)) if args.compact else []
            plan = make_batch_plan([save / ('Replay%03d.dat' % slot) for slot in args.replay],
                                   collect_all=args.collect_all, compact_rounds=compact)
        else:
            replay = save / ('Replay%03d.dat' % args.replay)
            plan = (make_template_plan(replay, player_meka=args.actor, equipment_ids=args.equipment,
                                       enemy_meka=args.enemy, enemy_cpu=args.enemy_cpu)
                    if args.mode == 'prepare-template' else make_plan(replay))
        exe = getattr(args, 'exe', None) or Path(manifest['exe_source'])
        pacs = getattr(args, 'pac', None) or [Path(p) for p in manifest['pac_sources']]
        case = prepare_case(base_dir=Path(manifest['base_dir']), exe_path=exe,
                            pac_paths=pacs,
                            save_dir=Path(manifest['original_save']), case_name=args.case,
                            save_seed_dir=save)
        write_json(case / 'background-plan.json', plan)
        print(json.dumps({'prepared': str(case), 'plan': plan}))
        return 0
    plan = json.loads((case / 'background-plan.json').read_text(encoding='utf-8'))
    timeout = plan['timeout_ms'] / 1000 + 30 if 'timeout_ms' in plan else 180
    launch_result = launch_case(case, timeout=timeout, observe_gameplay=True, observe_combat=plan.get('mode') != 'menu_preview',
                                background_plan=plan)
    state = json.loads((check_no_links(case / 'state.json')).read_text(encoding='utf-8'))
    report_root = check_no_links(PROJECT_ROOT / 'target/bhe-background-tests')
    report_root.mkdir(parents=True, exist_ok=True)
    report = {k: state.get(k) for k in ['case', 'status', 'failure', 'exit_code', 'background',
              'background_error', 'background_complete', 'background_rounds', 'background_round_evidence', 'background_batch_error', 'background_controller_sha256', 'exception_count', 'external_write_count',
              'owned_process_exit_confirmed', 'guard_cleanup_complete', 'cleanup_pending',
              'input_copy_cleanup', 'original_save_check', 'original_base_check', 'source_files_check']}
    report['launcher_result'] = launch_result
    template_valid = True
    if plan.get('mode') == 'menu_preview':
        rows = state.get('menu_previews', [])
        report.update(menu_previews=rows, preview_menu_exited=state.get('preview_menu_exited'), stop_reason=state.get('stop_reason'),
                      manifest_sha256=state.get('manifest_sha256'))
        template_valid = (launch_result == 0 and state.get('status') == 'exited'
                          and state.get('preview_menu_exited') is True
                          and len(rows) == len(plan['weapon_ids'])
                          and all(row['status'] == 'passed' for row in rows))
    elif plan.get('mode') == 'create_templates':
        readbacks = state.get('template_readbacks', [])
        report['template_readbacks'] = readbacks
        report['template_error'] = state.get('template_error')
        template_valid = (launch_result == 0 and state.get('status') == 'exited'
                          and len(readbacks) == len(plan['templates']) and not report['template_error'])
    elif plan.get('mode') == 'create_template':
        template_valid = False
        if state.get('background_complete') and state.get('exit_code') == 0 and state.get('failure') is None:
            try:
                replay = case / 'docs/GIGA/BALDRSKY_DIVEX/Save' / ('Replay%03d.dat' % plan['replay_slot'])
                result = validate_template(replay, plan)
                if 'training_opponent' in plan:
                    observed = (state.get('background') or {}).get('opponent', {}).get('actual', {})
                    report['template_opponent'] = observed
                    if (observed.get('selectedEnemy') != result['enemy_meka'] or observed.get('liveEnemy') != result['enemy_meka']
                            or observed.get('cpu') != result['enemy_cpu']):
                        raise ValueError('Game-written enemy/CPU does not match the verified training opponent')
                report['template_readback'] = result
                template_valid = True
            except (OSError, ValueError) as error:
                report['template_error'] = str(error)
    elif plan.get('mode') == 'hell_friendlies':
        template_valid = False
        if state.get('background_complete') and state.get('exit_code') == 0 and state.get('failure') is None:
            try:
                replay = case / 'docs/GIGA/BALDRSKY_DIVEX/Save' / ('HellReplay%03d.dat' % plan['replay_slot'])
                report['hell_readback'] = validate_hell_record(replay, plan)
                template_valid = True
            except (OSError, ValueError) as error:
                report['hell_error'] = str(error)
        scenario = summarize_hell_scenario(plan, (state.get('background') or {}).get('result'))
        if scenario is not None:
            report['hell_scenario'] = scenario
    if plan.get('mode') == 'replay_batch' and plan.get('collect_all') is True:
        rounds = state.get('background_rounds', [])
        complete = (launch_result == 0 and state.get('status') == 'exited' and state.get('exit_code') == 0
                    and state.get('background_complete') is True and state.get('failure') is None
                    and not state.get('background_batch_error') and len(rounds) == len(plan['rounds'])
                    and type(state.get('all_rounds_naturally_closed')) is bool)
        report['collection_complete'] = complete
        report['all_rounds_naturally_closed'] = state.get('all_rounds_naturally_closed') if complete else None
        report['unclosed_replay_slots'] = [item['replaySlot'] for item in rounds if item['naturallyClosed'] is False]
    write_json(report_root / (args.case + '.json'), report)
    print(json.dumps(report, ensure_ascii=True))
    if 'collection_complete' in report:
        if not report['collection_complete']:
            return 1
        return 0 if report['all_rounds_naturally_closed'] else 2
    complete = state.get('exit_code') == 0 and state.get('background_complete') and state.get('failure') is None and template_valid
    if not complete:
        return 1
    if 'hell_scenario' in report and not report['hell_scenario']['conditions_met']:
        return 2
    return 0


if __name__ == '__main__':
    raise SystemExit(run_cli(main))
