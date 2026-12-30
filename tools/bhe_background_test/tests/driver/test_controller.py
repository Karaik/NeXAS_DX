"""Offline contracts; native game behavior is accepted separately."""
import hashlib
import io
import json
from pathlib import Path
import struct
import sys
import tempfile
import unittest
from unittest.mock import patch
import zlib
import subprocess

TOOLS = Path(__file__).resolve().parents[3]
sys.path.insert(0, str(TOOLS))
from bhe_background_test import controller, run as background_cli
from bhe_runtime_session import PROJECT_ROOT
import bhe_runtime_session as runtime_session


class PlanTests(unittest.TestCase):
    def setUp(self):
        root = PROJECT_ROOT / 'target' / 'bhe-tmp'
        root.mkdir(parents=True, exist_ok=True)
        self.directory = tempfile.TemporaryDirectory(dir=root)
        self.addCleanup(self.directory.cleanup)
        self.path = Path(self.directory.name) / 'Replay022.dat'
        seed = bytearray(2732)
        struct.pack_into('<4I', seed, 0, 0, 112, 0, 68)
        struct.pack_into('<14i', seed, 1260, 0, -1, -1, -1, -1, -1, -1, -1, -1, -1, 22, 19, -1, -1)
        inputs = bytearray(720 * 8)
        struct.pack_into('<II', inputs, 30 * 8, 0x200, 0x200)
        def block(raw):
            compressed = zlib.compress(raw)
            return struct.pack('<II', len(raw), len(compressed)) + compressed
        self.path.write_bytes(struct.pack('<II', 104, 3852) + block(bytes(1112)) + block(seed) + block(inputs))

    def test_plan_uses_the_actual_replay_identity_and_plain_input_without_patching_seed(self):
        before = self.path.read_bytes()
        plan = controller.make_plan(self.path)
        self.assertEqual(plan.get('replay_slot'), 22)
        self.assertEqual(plan['frames'], 720)
        self.assertEqual((plan['player_meka'], plan['enemy_meka'], plan['map']), (112, 0, 68))
        self.assertEqual(plan['input_sha256'], hashlib.sha256(bytes(bytearray(30 * 8)) + struct.pack('<II', 0x200, 0x200) + bytes((720 - 31) * 8)).hexdigest())
        self.assertEqual(plan['replay_sha256'], hashlib.sha256(before).hexdigest())
        self.assertEqual(self.path.read_bytes(), before)

    def test_compact_observation_selects_only_named_rounds_without_changing_replay_identity(self):
        second = self.path.with_name('Replay023.dat')
        second.write_bytes(self.path.read_bytes())
        paths = [self.path, second]
        baseline = controller.make_batch_plan(paths)
        plan = controller.make_batch_plan(paths, compact_rounds=[2])
        self.assertIs(plan['rounds'][1].pop('compact_observation'), True)
        self.assertEqual(plan, baseline)
        for bad in ([0], [3], [True], [1, 1], ['2']):
            with self.subTest(bad=bad), self.assertRaises(ValueError):
                controller.make_batch_plan(paths, compact_rounds=bad)

    def test_non_replay_basename_and_invalid_format_are_rejected(self):
        other = self.path.with_name('HellReplay022.dat')
        other.write_bytes(self.path.read_bytes())
        with self.assertRaises(ValueError):
            controller.make_plan(other)
        self.path.write_bytes(b'not a training replay')
        with self.assertRaises(ValueError):
            controller.make_plan(self.path)

    def test_template_plan_reserves_an_empty_slot_without_writing_a_replay(self):
        output = self.path.with_name('Replay023.dat')
        plan = controller.make_template_plan(output)
        self.assertEqual((plan['mode'], plan['replay_slot'], plan['player_meka']),
                         ('create_template', 23, 109))
        self.assertEqual(plan['equipment_ids'], [0, -1, -1, -1, -1, -1, -1, -1, -1, -1, 20, 1, -1, -1])
        self.assertFalse(output.exists())
        with self.assertRaisesRegex(ValueError, 'private Save directory'):
            controller.script_for_case(output.parent / 'game/BaldrSky.exe', output, plan)
        output.write_bytes(b'existing private replay')
        with self.assertRaises(ValueError):
            controller.make_template_plan(output)
        self.assertEqual(output.read_bytes(), b'existing private replay')
        for basename in ('Replay000.dat', 'Replay101.dat', 'HellReplay024.dat'):
            with self.assertRaises(ValueError):
                controller.make_template_plan(output.with_name(basename))

    def requested_template_plan(self, output, actor, equipment):
        try:
            return controller.make_template_plan(output, player_meka=actor, equipment_ids=equipment)
        except TypeError as error:
            self.fail('Template request parameters are unsupported: ' + str(error))

    def test_template_request_uses_basename_slot_and_requires_explicit_non_naoto_equipment(self):
        equipment = [-1] * 9 + [22, -1, -1, 5, 6]
        for slot, actor in ((1, 104), (24, 107), (100, 113)):
            if actor == 113:
                equipment = [-1] * 9 + [22, -1, -1, 132, 152]
            with self.subTest(slot=slot, actor=actor):
                output = self.path.with_name('Replay%03d.dat' % slot)
                plan = self.requested_template_plan(output, actor, equipment)
                self.assertEqual((plan['replay_slot'], plan['player_meka'], plan['equipment_ids']),
                                 (slot, actor, equipment))
                self.assertEqual((plan['neutral_frames'], plan['enemy_cpu'], plan['mute'], plan['no_activate']),
                                 (30, 0, True, True))
                self.assertFalse(output.exists())
        equipment[9] = 152
        self.assertEqual(plan['equipment_ids'][9], 22, 'Plan must not alias the caller equipment list')
        with self.assertRaises(ValueError):
            self.requested_template_plan(self.path.with_name('Replay024.dat'), 113, equipment)
        equipment[9] = 131
        boundary = self.requested_template_plan(self.path.with_name('Replay024.dat'), 113, equipment)
        self.assertEqual(boundary['equipment_ids'][9:], [131, -1, -1, 132, 152])
        for actor in (104, 113):
            with self.subTest(missing_equipment_actor=actor), self.assertRaises(ValueError):
                self.requested_template_plan(self.path.with_name('Replay024.dat'), actor, None)

    def test_bfe_interleaved_fc_slots_and_initializer_boundaries(self):
        output = self.path.with_name('Replay025.dat')
        for actor, count, fc in ((115, 24, {17, 18, 19, 20, 21, 23}),
                                 (116, 32, {19, 22, 23, 31}), (117, 29, {17, 25}),
                                 (118, 14, {5, 13}), (119, 24, {9, 22, 23}),
                                 (120, 40, {8, 22, 23, 37, 38, 39}),
                                 (121, 16, {12, 13}), (122, 18, {12, 13, 14})):
            self.assertEqual(controller.make_preview_plan(actor, list(range(count + 1)))['player_meka'], actor)
            with self.assertRaises(ValueError):
                controller.make_preview_plan(actor, [count + 1])
            for weapon in range(count + 1):
                slot = 13 if weapon == count else 12 if weapon in fc else 9
                gear = [-1] * 9 + [-1, 1, 2, -1, -1]
                gear[slot] = weapon
                with self.subTest(actor=actor, weapon=weapon):
                    self.assertEqual(self.requested_template_plan(output, actor, gear)['equipment_ids'], gear)
                    wrong = [-1] * 9 + [-1, 1, 2, -1, -1]
                    wrong[9 if slot == 12 else 12] = weapon
                    with self.assertRaises(ValueError):
                        self.requested_template_plan(output, actor, wrong)
        for actor in (32, 34, 38, 40, 55, 57, 64, 66, 75, 78, 76.0):
            with self.subTest(actor=actor), self.assertRaises(ValueError):
                self.requested_template_plan(output, actor, [0] + [-1] * 13)

    def test_tooru_templates_keep_normal_fc_and_initializer_slots_separate(self):
        output = self.path.with_name('Replay024.dat')
        good = [-1] * 9 + [0, 62, 65, 66, 87]
        for gear in (good, [65] + [-1] * 11 + [86, -1], [1] + [-1] * 13):
            plan = self.requested_template_plan(output, 114, gear)
            self.assertEqual((plan['player_meka'], plan['equipment_ids'], plan['enemy_cpu']), (114, gear, 0))
        for actor in (9, 11, 67, 10.0, '10'):
            with self.subTest(actor=actor), self.assertRaises(ValueError):
                self.requested_template_plan(output, actor, good)
        for slot, weapons in ((0, [63, 64, 66]), (11, [86, 87]), (12, [0, 63, 65, 87]), (13, [1, 86, 88])):
            for weapon in weapons:
                gear = good.copy()
                gear[slot] = weapon
                with self.subTest(slot=slot, weapon=weapon), self.assertRaises(ValueError):
                    self.requested_template_plan(output, 114, gear)
        with self.assertRaises(ValueError):
            self.requested_template_plan(output, 114, None)
        self.assertFalse(output.exists())

    def test_tooru_equipment_matrix_covers_every_visible_weapon_and_keeps_real_combo_slots(self):
        requests = json.loads((TOOLS / 'bfe_background_test/tooru-templates.json').read_bytes())
        items = controller.make_templates_plan(self.path.parent, requests)['templates']
        self.assertTrue(all(item['player_meka'] == 114 and item['enemy_cpu'] == 0 for item in items))
        gears = [item['equipment_ids'] for item in items]
        self.assertTrue(all(gear[:9] == [-1] * 9 for gear in gears))
        normals = {w for gear in gears for w in gear[9:12] if w != -1}
        self.assertEqual(normals, set(range(63)) | {65})
        self.assertEqual({gear[12] for gear in gears}, set(range(66, 87)))
        self.assertEqual({gear[13] for gear in gears}, {87})
        self.assertIn([0, 32, 2, 66, 87], [gear[9:] for gear in gears])

    def test_template_request_rejects_invalid_actor_and_equipment_without_writing(self):
        output = self.path.with_name('Replay024.dat')
        good = [0] + [-1] * 13
        for actor in (102, 127, True, 109.0, '109'):
            with self.subTest(actor=actor), self.assertRaises(ValueError):
                self.requested_template_plan(output, actor, good)
        invalid = [good[:-1], good + [-1], [-1] * 14, [-1] * 12 + [5, 6],
                   [153] + [-1] * 13, [-2] + [-1] * 13,
                   [True] + [-1] * 13, [0.0] + [-1] * 13, ['0'] + [-1] * 13]
        for equipment in invalid:
            with self.subTest(equipment=equipment), self.assertRaises(ValueError):
                self.requested_template_plan(output, 107, equipment)
        self.assertFalse(output.exists())

    def test_akao_templates_admit_only_her_ordinary_fc_and_initializer_slots(self):
        output = self.path.with_name('Replay001.dat')
        for fc in (17, 18, 19, 20, -1):
            gear = [-1] * 9 + [0, 15, 16, fc, 21]
            plan = self.requested_template_plan(output, 103, gear)
            self.assertEqual((plan['player_meka'], plan['equipment_ids']), (103, gear))
        for slot, value in ((0, 17), (11, 20), (12, 16), (12, 21), (13, 20), (13, 22)):
            invalid = gear.copy()
            invalid[slot] = value
            with self.subTest(slot=slot, value=value), self.assertRaises(ValueError):
                self.requested_template_plan(output, 103, invalid)

    def test_requested_template_readback_requires_the_planned_file_and_complete_contract(self):
        output = self.path.with_name('Replay001.dat')
        equipment = [-1] * 9 + [22, -1, -1, 5, 6]
        plan = self.requested_template_plan(output, 107, equipment)
        replay = controller.parse_replay(self.path.read_bytes())
        seed = bytearray(replay.blocks[1].decoded)
        struct.pack_into('<I', seed, 4, 107)
        struct.pack_into('<14i', seed, 1260, *equipment)
        def block(raw):
            encoded = zlib.compress(raw)
            return struct.pack('<II', len(raw), len(encoded)) + encoded
        output.write_bytes(self.path.read_bytes()[:8] + replay.blocks[0].encoded + block(seed) + block(bytes(30 * 8)))
        before = output.read_bytes()
        result = controller.validate_template(output, plan)
        self.assertEqual((result['replay_slot'], result['player_meka'], result['equipment_ids']),
                         (1, 107, equipment))
        self.assertEqual(output.read_bytes(), before)
        other = output.with_name('Replay024.dat')
        other.write_bytes(before)
        with self.assertRaises(ValueError):
            controller.validate_template(other, plan)
        for change in ({'replay_slot': 24}, {'replay_slot': True}, {'replay_slot': 1.0},
                       {'player_meka': 107.0}, {'equipment_ids': [0] + [-1] * 13},
                       {'enemy_cpu': 1}, {'enemy_cpu': False}, {'neutral_frames': 0}, {'neutral_frames': 30.0},
                       {'mute': False}, {'mute': 1}, {'no_activate': False}, {'no_activate': 1}, {'extra': 1}):
            with self.subTest(change=change), self.assertRaises(ValueError):
                controller.validate_template(output, {**plan, **change})
        incomplete = dict(plan)
        del incomplete['equipment_ids']
        with self.assertRaises(ValueError):
            controller.validate_template(output, incomplete)

    def test_requested_template_launch_rechecks_slot_types_contract_and_existing_output(self):
        save = Path(self.directory.name) / 'docs/GIGA/BALDRSKY_DIVEX/Save'
        save.mkdir(parents=True)
        output = save / 'Replay001.dat'
        equipment = [-1] * 9 + [22] + [-1] * 4
        plan = self.requested_template_plan(output, 107, equipment)
        exe = Path(self.directory.name) / 'game/not-launched.exe'
        for change in ({'replay_slot': True}, {'replay_slot': 1.0}, {'player_meka': 107.0},
                       {'neutral_frames': 1}, {'neutral_frames': 30.0}, {'enemy_cpu': 1},
                       {'enemy_cpu': False}, {'mute': 1}, {'no_activate': 1}, {'extra': 1}):
            with self.subTest(change=change), self.assertRaises(ValueError):
                controller.script_for_case(exe, output, {**plan, **change})
        output.write_bytes(b'preserve the existing replay')
        with self.assertRaisesRegex(ValueError, 'already exists'):
            controller.script_for_case(exe, output, plan)
        self.assertEqual(output.read_bytes(), b'preserve the existing replay')

    def test_single_opponent_template_rechecks_the_real_enemy_and_cpu_from_seed(self):
        path = self.path.with_name('Replay077.dat')
        gear = [-1] * 9 + [18, 23, -1, -1, -1]
        try:
            plan = controller.make_template_plan(path, player_meka=107, equipment_ids=gear, enemy_meka=97, enemy_cpu=3)
        except TypeError as error:
            self.fail(f'Single template lacks requested opponent settings: {error}')
        self.assertEqual(plan['training_opponent'], {'enemy_meka': 97, 'enemy_cpu': 3})
        for bad in ({'enemy_meka': -1}, {'enemy_meka': False}, {'enemy_cpu': True}, {'enemy_cpu': 4}):
            with self.assertRaises(ValueError):
                controller.make_template_plan(path, player_meka=107, equipment_ids=gear, **bad)
        default = controller.make_template_plan(path, player_meka=107, equipment_ids=gear)
        self.assertNotIn('training_opponent', default)
        ai_only = controller.make_template_plan(path, player_meka=107, equipment_ids=gear, enemy_cpu=3)
        self.assertIsNone(ai_only['training_opponent']['enemy_meka'])
        single = controller.parse_replay(self.path.read_bytes())
        def write_seed(enemy, cpu):
            seed = bytearray(single.blocks[1].decoded)
            struct.pack_into('<3I', seed, 4, 107, enemy, 68)
            struct.pack_into('<I', seed, 24, cpu)
            struct.pack_into('<14i', seed, 1260, *gear)
            def block(raw):
                encoded = zlib.compress(raw)
                return struct.pack('<II', len(raw), len(encoded)) + encoded
            path.write_bytes(single.data[:8] + single.blocks[0].encoded + block(seed) + block(bytes(31 * 8)))
        write_seed(97, 3)
        self.assertEqual(controller.validate_template(path, plan)['enemy_cpu'], 3)
        with self.assertRaises(ValueError):
            controller.validate_template(path, default)
        write_seed(27, 3)
        with self.assertRaisesRegex(ValueError, 'enemy'):
            controller.validate_template(path, plan)
        self.assertEqual(controller.validate_template(path, ai_only)['enemy_meka'], 27)
        write_seed(97, 0)
        with self.assertRaisesRegex(ValueError, 'CPU'):
            controller.validate_template(path, plan)
        with self.assertRaises(ValueError):
            controller.make_templates_plan(path.parent, [dict(actor=107, equipment=gear, replay=78, enemy_cpu=3)])

    def test_opponent_cli_receipt_compares_the_saved_seed_with_the_verified_live_enemy(self):
        root = Path(self.directory.name)
        runtime = root / 'target/bhe-playable-runtime'
        source = runtime / 'prior'
        (source / 'docs/GIGA/BALDRSKY_DIVEX/Save').mkdir(parents=True)
        case = runtime / 'frida-background-opponent'
        save = case / 'docs/GIGA/BALDRSKY_DIVEX/Save'
        save.mkdir(parents=True)
        (source / 'manifest.json').write_text(json.dumps({
            'exe_source':'source.exe', 'pac_sources':['Update3.pac'], 'base_dir':'base', 'original_save':'save'
        }), encoding='utf-8')
        gear = [-1] * 9 + [18, 23, -1, -1, -1]
        argv = ['run.py', 'prepare-template', '--case', case.name, '--from-case', source.name, '--replay', '77',
                '--actor', '107', '--enemy-cpu', '3', '--equipment', *map(str, gear)]
        with (patch.object(runtime_session, 'PROJECT_ROOT', root), patch.object(background_cli, 'PROJECT_ROOT', root),
              patch.object(background_cli, 'RUNTIME_ROOT', runtime), patch.object(background_cli, 'prepare_case', return_value=case),
              patch.object(background_cli, 'launch_case', return_value=0), patch.object(sys, 'argv', argv),
              patch('sys.stdout', new_callable=io.StringIO)):
            self.assertEqual(background_cli.main(), 0)
            plan = json.loads((case / 'background-plan.json').read_text(encoding='utf-8'))
            self.assertEqual(plan['training_opponent'], {'enemy_meka': None, 'enemy_cpu': 3})
            # Use the inherited opponent from disk, then compare it to the independent live receipt.
            raw = controller.parse_replay(self.path.read_bytes())
            seed = bytearray(raw.blocks[1].decoded)
            struct.pack_into('<3I', seed, 4, 107, 97, 68)
            struct.pack_into('<I', seed, 24, 3)
            struct.pack_into('<14i', seed, 1260, *gear)
            def block(data):
                packed = zlib.compress(data)
                return struct.pack('<II', len(data), len(packed)) + packed
            (save / 'Replay077.dat').write_bytes(raw.data[:8] + raw.blocks[0].encoded + block(seed) + block(bytes(31 * 8)))
            actual = {'selectedEnemy': 27, 'liveEnemy': 27, 'cpu': 3, 'moveAi': 1, 'attackAi': 1}
            state = {'status':'exited','exit_code':0,'background_complete':True,'background':{'opponent':{'actual':actual}}}
            with patch.object(sys, 'argv', ['run.py', 'run', '--case', case.name]):
                (case / 'state.json').write_text(json.dumps(state), encoding='utf-8')
                self.assertEqual(background_cli.main(), 1)
                actual.update(selectedEnemy=97, liveEnemy=97)
                (case / 'state.json').write_text(json.dumps(state), encoding='utf-8')
                self.assertEqual(background_cli.main(), 0)
                report = json.loads((root / 'target/bhe-background-tests' / f'{case.name}.json').read_text(encoding='utf-8'))
                self.assertEqual(report['template_readback']['enemy_meka'], 97)
                self.assertEqual(report['template_opponent'], actual)

    def test_practice_opponent_normal_menu_pages_verifies_enabled_rows_and_live_cpu(self):
        script = r'''
const assert=require('node:assert/strict'),fs=require('node:fs'),vm=require('node:vm');
const file=process.argv[1];assert.ok(fs.existsSync(file),'missing opt-in normal practice menu route');
const ids=Array.from({length:110},(_,i)=>i);
let page=0, chosen=0,live=0,cpu=0,move=0,attack=0,enemyMenu=false,locked=false,ready=true,optionsShown=false;
const events=[],actions=[],nil={isNull:()=>true};
const button=(cmd)=>({isNull:()=>false,readPointer:()=>({equals:x=>x===(cmd>=519?0x7E2AE4:0x7E158C)}),
 add(offset){return {readS32:()=>offset===0x394?ids[6*page+cmd-519]:cmd-519,readU8:()=>locked&&cmd>=519?1:0};}});
const begin={isNull:()=>false,add:offset=>({readS32:()=>ids[offset/4]})};
const menu={isNull:()=>!enemyMenu,add:offset=>({readPointer:()=>offset===0x3DC?begin:{sub:()=>({toInt32:()=>ids.length*4})}})};
const target={isNull:()=>false,add:()=>({readPointer:()=>({isNull:()=>false,add:()=>({readU32:()=>live})})})};
const ctx={bgCurrentTemplate:{training_opponent:{enemy_meka:97,enemy_cpu:3}},bgStats:{stage:'template_opponent_check'},
 bgTemplateMenu:()=>menu,bgTemplateButton:button,bgTemplateCommandId:-1,bgGlobal:x=>x,
 bgU32:a=>({0x874EF0:chosen,0x874EEC:cpu,0x87749C:page}[a]??0),
 bgU8:a=>({0x86CD34:move,0x86CD2B:attack}[a]??0),
 bgPointer:a=>a===0x86CE14?{isNull:()=>false,add:()=>({readPointer:()=>target})}:nil,
 bgTemplateTrainingReady:()=>ready,bgButtonAvailable:cmd=>cmd>=175&&cmd<=178?optionsShown:true,
 bgTemplateSelected:(_,cmd)=>cmd===ctx.bgTemplateCommandId,bgTemplateRequireLoadout:()=>{},
 bgTemplateOpen:(_,cmds,next)=>{actions.push(cmds[0]);ctx.bgStats.stage=next;
    if(cmds[0]===153)enemyMenu=true;if(cmds[0]===2)page++;if(cmds[0]===1)page--;},
 bgTemplateFocus:(_,cmd,next)=>{actions.push(cmd);ctx.bgTemplateCommandId=cmd;ctx.bgStats.stage=next;},
 bgTemplatePulse:(mask,check,next)=>{assert.equal(mask,0x100);assert.equal(check(),true);ctx.bgStats.stage=next;
   const c=ctx.bgTemplateCommandId;if(c>=519){chosen=97;enemyMenu=false;}
   if(c===156){cpu=1;move=1;optionsShown=true;}if(c===178){cpu=3;move=1;attack=1;}},
 bgEmit:(type,data)=>events.push({type,...data})};
vm.createContext(ctx);vm.runInContext(fs.readFileSync(file,'utf8'),ctx);
const step=()=>ctx.bgTemplateOpponentTick({},ctx.bgStats.stage,0);
for(let i=0;i<80&&chosen!==97;i++)step();
assert.equal(chosen,97);assert.ok(actions.includes(153));assert.ok(actions.includes(2));
assert.equal(actions.some(c=>c===155),false);
for(let i=0;i<3;i++)step();
assert.equal(actions.includes(156),false,'new enemy selection must reach the actual live actor');
live=97;
for(let i=0;i<30&&ctx.bgStats.stage!=='template_recording';i++)step();
assert.ok(actions.includes(156));assert.ok(actions.includes(178));assert.equal(actions.at(-1),155);
assert.equal(attack,1);assert.equal(ctx.bgStats.stage,'template_recording');
ctx.bgStats.stage='template_opponent_list';locked=true;enemyMenu=true;
assert.throws(step,/locked|disabled/);
locked=false;ids.splice(ids.indexOf(97),1);assert.throws(step,/absent/);
'''
        path = (Path(__file__).resolve().parents[2] / 'driver/preview/opponent.js')
        result = subprocess.run(['node', '-e', script, str(path)], capture_output=True, text=True)
        self.assertEqual(result.returncode, 0, result.stderr[-2000:])

    def test_template_batch_keeps_multiple_actor_and_loadout_plans_and_refuses_occupied_slots(self):
        save = Path(self.directory.name)
        gear = [[0] + [-1] * 13, [-1] * 9 + [22, 20, 19, 16, 17], [3] + [-1] * 13]
        requests = [dict(replay=n, actor=actor, equipment=e) for n, actor, e in zip((53, 54, 55), (109, 107, 107), gear)]
        try:
            plan = controller.make_templates_plan(save, requests)
        except AttributeError as error:
            self.fail(f'Missing batch of normal UI templates: {error}')
        for item, request in zip(plan['templates'], requests, strict=True):
            self.assertEqual(item, controller.make_template_plan(save / f"Replay{request['replay']:03d}.dat",
                             player_meka=request['actor'], equipment_ids=request['equipment']))
        for bad in ([], [requests[0], requests[0]], [{**requests[1], 'equipment': [-1] * 14}],
                    [{**requests[1], 'replay': True}], [{**requests[0], 'equipment': None}]):
            with self.assertRaises(ValueError):
                controller.make_templates_plan(save, bad)
        (save / 'Replay054.dat').write_bytes(b'prior')
        with self.assertRaisesRegex(ValueError, 'already exists'):
            controller.make_templates_plan(save, requests)
        self.assertEqual((save / 'Replay054.dat').read_bytes(), b'prior')

    def test_prepare_templates_cli_prepares_one_copy_after_all_slots_are_valid(self):
        root = Path(self.directory.name)
        runtime = root / 'target/bhe-playable-runtime'
        source, case = runtime / 'seed', runtime / 'frida-background-templates'
        save = source / 'docs/GIGA/BALDRSKY_DIVEX/Save'
        save.mkdir(parents=True)
        case.mkdir()
        (source / 'manifest.json').write_text(json.dumps({
            'exe_source': 'source.exe', 'pac_sources': ['Update3.pac'], 'base_dir': 'base', 'original_save': 'save'
        }), encoding='utf-8')
        spec = root / 'plan.json'
        spec.write_text(json.dumps([dict(replay=53, actor=105, equipment=[0] + [-1] * 13),
                                    dict(replay=54, actor=112, equipment=[17] + [-1] * 13)]), encoding='utf-8')
        argv = ['run.py', 'prepare-templates', '--case', case.name, '--from-case', source.name, '--plan', str(spec)]
        with (patch.object(runtime_session, 'PROJECT_ROOT', root), patch.object(background_cli, 'RUNTIME_ROOT', runtime),
              patch.object(background_cli, 'prepare_case', return_value=case) as prepare,
              patch.object(sys, 'argv', argv), patch('sys.stdout', new_callable=io.StringIO)):
            self.assertEqual(background_cli.main(), 0)
            plan = json.loads((case / 'background-plan.json').read_text(encoding='utf-8'))
            self.assertEqual([(t['player_meka'], t['replay_slot']) for t in plan['templates']], [(105, 53), (112, 54)])
            (save / 'Replay054.dat').write_bytes(b'keep')
            with self.assertRaisesRegex(ValueError, 'already exists'):
                background_cli.main()
        prepare.assert_called_once()

    def test_template_batch_readback_preserves_only_completed_valid_earlier_items(self):
        save = Path(self.directory.name)
        a, b = [0] + [-1] * 13, [17] + [-1] * 13
        requests = [dict(replay=53, actor=105, equipment=a), dict(replay=54, actor=105, equipment=b)]
        try:
            plan = controller.make_templates_plan(save, requests)
        except AttributeError as error:
            self.fail(f'Missing batch readback: {error}')
        accepted = []
        def record(slot, actor, gear, cpu=0):
            seed = bytearray(2732)
            struct.pack_into('<3I', seed, 4, actor, 0, 68)
            struct.pack_into('<I', seed, 24, cpu)
            struct.pack_into('<14i', seed, 1260, *gear)
            def block(data):
                encoded = zlib.compress(data)
                return struct.pack('<II', len(data), len(encoded)) + encoded
            data = struct.pack('<II', 104, 3852) + block(bytes(1112)) + block(seed) + block(bytes(31 * 8))
            (save / f'Replay{slot:03d}.dat').write_bytes(data)
            return {'index': slot - 52, 'replaySlot': slot, 'lifecycleExited': True,
                    'observedFile': {'bytes': len(data), 'sha256': hashlib.sha256(data).hexdigest()}}
        first = record(53, 105, a)
        for bad in ({**first, 'index': 2}, {**first, 'lifecycleExited': False},
                    {**first, 'observedFile': {'bytes': 10, 'sha256': 'a' * 64}}):
            with self.assertRaises(ValueError):
                controller.accept_template_output(save, plan, accepted, bad)
        controller.accept_template_output(save, plan, accepted, first)
        with self.assertRaises(ValueError):
            controller.accept_template_output(save, plan, accepted, first)
        second = record(54, 105, b, cpu=3)
        with self.assertRaisesRegex(ValueError, 'CPU'):
            controller.accept_template_output(save, plan, accepted, second)
        self.assertEqual([v['replay_slot'] for v in accepted], [53])
        second = record(54, 105, b)
        controller.accept_template_output(save, plan, accepted, second)
        self.assertEqual([v['equipment_ids'] for v in accepted], [a, b])

    def test_native_template_batch_waits_for_readback_and_reopens_normal_training(self):
        native = (Path(__file__).resolve().parents[2] / 'driver/core/native.js')
        script = r'''
const assert=require('node:assert/strict'), fs=require('node:fs'), vm=require('node:vm');
const source=fs.readFileSync(process.argv[1],'utf8');
const start=source.indexOf('function bgTemplateBatchAfterExit('),end=source.indexOf('function bgTemplateTick(',start);
assert.ok(start>=0&&end>start,'missing native template batch handoff');
const items=[{player_meka:105,replay_slot:53},{player_meka:112,replay_slot:54},{player_meka:112,replay_slot:55}];
let receiver=null,ready=false;
const rows=[], ctx={backgroundPlan:{templates:items}, bgCurrentTemplate:items[0],bgTemplateIndex:0,
  bgTemplateReadback:null,bgTemplateTrainingReady:()=>ready,bgTaskSlot:{readPointer:()=>({isNull:()=>true})},
  bgInputSlot:{readU32:()=>0},bgStats:{stage:'verifying_exit'},bgTemplateInputCheck:null,
  bgTemplateFile:{bytes:900,sha256:'a'.repeat(64)},bgTemplateFileStable:2,bgTemplateCleared:true,
  bgTemplateRecordFrame:23,bgTemplateConfirmed:true,bgTemplatePage:2,bgTemplateRow:{relative:3},
  bgNativeRunning:{readU32:()=>0},bgEmit:(type,payload)=>rows.push({type,...payload}),
  recv:(_,cb)=>{receiver=cb;}};
vm.createContext(ctx);vm.runInContext(source.slice(start,end),ctx);
const step=()=>ctx.bgTemplateBatchAfterExit(100);
assert.equal(step(),false);assert.equal(receiver,null);
ready=true;
for(const [index,item] of items.entries()) {
  ctx.bgStats.stage='verifying_exit';ctx.bgTemplateFile={bytes:900,sha256:'a'.repeat(64)};ctx.bgTemplateFileStable=2;
  assert.equal(step(),false);assert.equal(rows.at(-1).replaySlot,item.replay_slot);
  assert.equal(ctx.bgTemplateIndex,index);
  assert.equal(step(),false);assert.equal(rows.length,index+1);
  receiver({payload:{index:index+1,replaySlot:item.replay_slot,ok:true}});
  assert.equal(step(),index===2);
  if(index<2){assert.equal(ctx.bgCurrentTemplate,items[index+1]);assert.equal(ctx.bgStats.stage,'training');
    assert.equal(ctx.bgTemplateRecordFrame,null);assert.equal(ctx.bgTemplateConfirmed,false);assert.equal(ctx.bgTemplateCleared,false);}
}
ctx.bgTemplateReadback=null;ctx.bgTemplateIndex=0;ctx.bgCurrentTemplate=items[0];ctx.bgTemplateFileStable=2;
assert.equal(step(),false);receiver({payload:{index:1,replaySlot:53,ok:false,error:'invalid CPU'}});
assert.throws(step,/invalid CPU/);assert.equal(ctx.bgTemplateIndex,0);
'''
        result = subprocess.run(['node', '-e', script, str(native)], capture_output=True, text=True)
        self.assertEqual(result.returncode, 0, result.stderr[-2200:])

    def test_template_readback_requires_the_actual_actor_loadout_and_neutral_frames(self):
        output = self.path.with_name('Replay023.dat')
        plan = controller.make_template_plan(output)
        def save(actor=109, equipment=None, frames=30, pressed=False, enemy_cpu=0):
            seed = bytearray(2732)
            struct.pack_into('<4I', seed, 0, 0, actor, 0, 68)
            struct.pack_into('<I', seed, 24, enemy_cpu)
            struct.pack_into('<14i', seed, 1260, *(equipment or [0, -1, -1, -1, -1, -1, -1, -1, -1, -1, 20, 1, -1, -1]))
            inputs = bytearray(frames * 8)
            if pressed:
                struct.pack_into('<II', inputs, 0, 0x100, 0x100)
            def block(raw):
                compressed = zlib.compress(raw)
                return struct.pack('<II', len(raw), len(compressed)) + compressed
            output.write_bytes(struct.pack('<II', 104, 3852) + block(bytes(1112)) + block(seed) + block(inputs))
        save()
        before = output.read_bytes()
        result = controller.validate_template(output, plan)
        self.assertEqual((result['player_meka'], result['frames']), (109, 30))
        self.assertEqual((result.get('enemy_meka'), result.get('map'), result.get('enemy_cpu')), (0, 68, 0))
        self.assertEqual(output.read_bytes(), before)
        for bad in [{'actor': 112}, {'frames': 29}, {'pressed': True}, {'enemy_cpu': 1},
                    {'equipment': [0] + [-1] * 13}]:
            save(**bad)
            with self.assertRaises(ValueError, msg=str(bad)):
                controller.validate_template(output, plan)

    def test_template_ui_state_preserves_a0_pages_to_the_slot_and_requires_selected_yes(self):
        policy = (Path(__file__).resolve().parents[2] / 'driver/core/policy.js')
        script = r'''
const assert=require('node:assert/strict');
const {backgroundTemplateEquipmentAction:equipment,backgroundReplayRowAction:row,
       backgroundTemplateSaveConfirmAllowed:confirm}=require(process.argv[1]);
const goal=[0,-1,-1,-1,-1,-1,-1,-1,-1,-1,20,1,-1,-1];
assert.deepEqual(equipment([4,5,...Array(12).fill(-1)],goal,false),{kind:'equip',slot:0,weapon:0});
assert.deepEqual(equipment([0,5,...Array(12).fill(-1)],goal,false),{kind:'clear',slot:1});
assert.deepEqual(equipment([0,...Array(13).fill(-1)],goal,false),{kind:'cleared'});
assert.deepEqual(equipment([0,...Array(13).fill(-1)],goal,true),{kind:'equip',slot:10,weapon:20});
assert.deepEqual(equipment([0,...Array(9).fill(-1),20,-1,-1,-1],goal,true),{kind:'equip',slot:11,weapon:1});
assert.equal(equipment(goal,goal,true),null);
assert.deepEqual(row(0,22),{kind:'next'});
assert.deepEqual(row(30,22),{kind:'previous'});
assert.deepEqual(row(20,22),{kind:'row',command:78,index:22,relative:2});
assert.deepEqual(row(12,22),{kind:'next'});
assert.deepEqual(row(13,22),{kind:'row',command:85,index:22,relative:9});
assert.throws(()=>row(95,22));
const good={dialogMatches:true,dialogState:2,dialogKind:0,selectedCommand:665,slotIndex:22,expectedSlotIndex:22,relative:2,expectedRelative:2,confirmationEnabled:true};
assert.equal(confirm(good),true);
for(const change of [{dialogMatches:false},{dialogState:3},{dialogKind:2},{selectedCommand:666},{slotIndex:21},{expectedSlotIndex:21},{relative:3},{confirmationEnabled:false}])
  assert.equal(confirm({...good,...change}),false,JSON.stringify(change));
'''
        result = subprocess.run(['node', '-e', script, str(policy)], capture_output=True, text=True)
        self.assertEqual(result.returncode, 0, result.stderr[-2000:])

    def test_template_policy_protects_first_nonempty_ordinary_slot_before_clearing(self):
        policy = (Path(__file__).resolve().parents[2] / 'driver/core/policy.js')
        script = r'''
const assert=require('node:assert/strict');
const {backgroundTemplateEquipmentAction:equipment,backgroundTemplateSaveConfirmAllowed:confirm}=require(process.argv[1]);
const target=[...Array(9).fill(-1),22,-1,-1,5,6];
const current=[0,...Array(13).fill(-1)];
assert.deepEqual(equipment(current,target,false),{kind:'equip',slot:9,weapon:22});
assert.deepEqual(equipment(current,target,false),{kind:'equip',slot:9,weapon:22},'no clearing before actual anchor readback');
current[9]=22;
assert.deepEqual(equipment(current,target,false),{kind:'clear',slot:0});
current[0]=-1;
assert.deepEqual(equipment(current,target,false),{kind:'cleared'});
assert.deepEqual(equipment(current,target,true),{kind:'equip',slot:12,weapon:5});
current[12]=5;
assert.deepEqual(equipment(current,target,true),{kind:'equip',slot:13,weapon:6});
current[13]=6;
assert.equal(equipment(current,target,true),null);
for(const invalid of [Array(14).fill(-1),[...Array(12).fill(-1),5,6],[153,...Array(13).fill(-1)],[true,...Array(13).fill(-1)]])
  assert.throws(()=>equipment(current,invalid,false));
for(const index of [0,23,99]) {
  const good={dialogMatches:true,dialogState:2,dialogKind:0,selectedCommand:665,slotIndex:index,expectedSlotIndex:index,relative:9,expectedRelative:9,confirmationEnabled:true};
  assert.equal(confirm(good),true);
  assert.equal(confirm({...good,slotIndex:index===0?1:0}),false);
  for(const expected of [-1,100,true,1.5]) assert.equal(confirm({...good,expectedSlotIndex:expected}),false);
}
'''
        result = subprocess.run(['node', '-e', script, str(policy)], capture_output=True, text=True)
        self.assertEqual(result.returncode, 0, result.stderr[-3000:])

    def test_native_poll_isolates_physical_ui_in_every_mode_and_active_state(self):
        native = (Path(__file__).resolve().parents[2] / 'driver/core/native.js')
        policy = (Path(__file__).resolve().parents[2] / 'driver/core/policy.js')
        script = r'''
const assert=require('node:assert/strict'),fs=require('node:fs'),vm=require('node:vm');
const source=fs.readFileSync(process.argv[1],'utf8');
const start=source.indexOf("bgListeners.push(Interceptor.attach(bgAddr('input'),"),end=source.indexOf('\nfunction bgButtonAvailable(',start);
assert.ok(start>=0&&end>start);
for(const mode of ['create_template','replay_batch','replay']) {
  let hook,edge=0x40,held=0x40,active=0,objectId=81;
  const raw=new Map([0x876F6C,0x876F70,0x876F7C,0x876F80,0x876F84,0x876F88,0x876F8C,0x876F90,0x877090].map(address=>[address,17]));
  const table={equals:()=>true},selected={isNull:()=>false,add:()=>({readU8:()=>1})};
  const manager={isNull:()=>false,readPointer:()=>table,add:offset=>
    offset===0x100?{readPointer:()=>selected}:{readS32:()=>objectId}};
  const context={bgBatchMode:mode==='replay_batch',bgU8:()=>active,bgU32:()=>1,
    bgGlobal:address=>({writeU32:value=>{if(address===0x876F78)edge=value;else if(address===0x876F74)held=value;else {assert.ok(raw.has(address));raw.set(address,value);}},
      writeS32:value=>{assert.ok(raw.has(address));raw.set(address,value);},
      writeByteArray:value=>{assert.ok(address===0x876F90||address===0x877090);const bytes=new Uint8Array(value);assert.equal(bytes.length,256);assert.ok(Array.from(bytes).every(v=>v===0));raw.set(address,0);}}),
    bgFailed:false,bgStats:{stage:'boot'},bgTitleConfirmed:false,bgPointer:()=>manager,bgBase:{add:()=>table},
    bgAddr:()=>0,bgListeners:[],Interceptor:{attach:(_address,callbacks)=>{hook=callbacks;return {}; }},
    backgroundTitleConfirmAllowed:require(process.argv[2]).backgroundTitleConfirmAllowed,
    bgEmit:()=>{},bgFail:message=>{throw Error(message);}};
  vm.createContext(context);vm.runInContext(source.slice(start,end),context);
  hook.onLeave();assert.deepEqual([edge,held],[0,0],mode+' must discard real input while no replay is active');
  for(const [address,value] of raw) assert.equal(value,[0x876F88,0x876F8C].includes(address)?-1:0,'raw UI input '+address.toString(16)+' must not follow the physical mouse/keyboard');
  objectId=80;hook.onLeave();assert.deepEqual([edge,held],[0x100,0x100],'planned ordinary title input survives neutralization');
  context.bgStats.stage='playing';active=1;edge=0x200;held=0x204;for(const address of raw.keys())raw.set(address,17);
  hook.onLeave();assert.deepEqual([edge,held],[0,0],'physical polling must remain isolated during playback');
  for(const [address,value] of raw) assert.equal(value,[0x876F88,0x876F8C].includes(address)?-1:0);
  // The real 4C2600 later replaces 876F78/74 from the immutable replay buffer.
  // This actual polling callback is allowed to write only the UI addresses above.
}
'''
        result = subprocess.run(['node', '-e', script, str(native), str(policy)], capture_output=True, text=True)
        self.assertEqual(result.returncode, 0, result.stderr[-2500:])

    def test_native_template_save_wait_uses_the_planned_absolute_slot_and_confirmation(self):
        native = (Path(__file__).resolve().parents[2] / 'driver/core/native.js')
        policy = (Path(__file__).resolve().parents[2] / 'driver/core/policy.js')
        script = r'''
const assert=require('node:assert/strict'),fs=require('node:fs'),vm=require('node:vm');
const source=fs.readFileSync(process.argv[1],'utf8');
const start=source.indexOf('function bgTemplateTick('),end=source.indexOf("\nbgListeners.push(Interceptor.attach(bgAddr('practice')",start);
assert.ok(start>=0&&end>start);
const nil={isNull:()=>true},table={};
for(const slot of [1,24,100]) {
  const selected={isNull:()=>false,add:()=>({readS32:()=>665})};
  const dialog={isNull:()=>false,readPointer:()=>({equals:value=>value===table}),add:offset=>
    offset===0x100?{readPointer:()=>selected}:{readS32:()=>offset===0x90?2:0}};
  let observedIndex=slot-1,pulses=0;
  const context={backgroundPlan:{mode:'create_template'},bgCurrentTemplate:{replay_slot:slot},bgTaskSlot:{readPointer:()=>nil},bgNativeRunning:{readU32:()=>0},
    bgFrameCount:{readU32:()=>1},bgTemplateDecisionFrame:-1,bgInputSlot:{readU32:()=>0},
    bgU32:address=>address===0x87954C?1:64,bgPointer:address=>address===0xBF2478?dialog:nil,
    bgStats:{stage:'template_save_wait'},bgTemplateRow:{relative:9},bgTemplateConfirmed:false,
    bgGlobal:()=>table,backgroundTemplateSaveConfirmAllowed:require(process.argv[2]).backgroundTemplateSaveConfirmAllowed,
    bgTemplatePulse:(mask,check)=>{assert.equal(mask,0x100);assert.equal(check(),true);pulses++;}};
  vm.createContext(context);vm.runInContext(source.slice(start,end),context);
  const sys={add:offset=>({readS32:()=>offset===0x150?observedIndex:9})};
  context.bgTemplateTick(sys,0);assert.equal(pulses,1);
  context.bgTemplateDecisionFrame=-1;context.bgTemplateConfirmed=false;observedIndex=slot===23?23:22;
  assert.throws(()=>context.bgTemplateTick(sys,1),/save selector/);
}
'''
        result = subprocess.run(['node', '-e', script, str(native), str(policy)], capture_output=True, text=True)
        self.assertEqual(result.returncode, 0, result.stderr[-3000:])

    def test_batch_plan_preserves_each_replay_identity_and_rejects_changed_inputs(self):
        save = Path(self.directory.name) / 'docs/GIGA/BALDRSKY_DIVEX/Save'
        save.mkdir(parents=True)
        first = save / 'Replay024.dat'
        second = save / 'Replay025.dat'
        first.write_bytes(self.path.read_bytes())
        original = controller.parse_replay(first.read_bytes())
        inputs = bytearray(original.blocks[2].decoded)
        struct.pack_into('<II', inputs, 44 * 8, 0x100, 0x100)
        def block(raw):
            compressed = zlib.compress(raw)
            return struct.pack('<II', len(raw), len(compressed)) + compressed
        second.write_bytes(first.read_bytes()[:8] + original.blocks[0].encoded + original.blocks[1].encoded + block(inputs))
        before = [first.read_bytes(), second.read_bytes()]
        plan = controller.make_batch_plan([first, second])
        self.assertEqual([r['replay_slot'] for r in plan['rounds']], [24, 25])
        self.assertNotEqual(plan['rounds'][0]['input_sha256'], plan['rounds'][1]['input_sha256'])
        self.assertEqual([first.read_bytes(), second.read_bytes()], before)
        self.assertGreaterEqual(plan['rounds'][0]['play_timeout_ms'], 720 * 1000 / 60)
        with self.assertRaises(ValueError):
            controller.make_batch_plan([first, first])
        struct.pack_into('<II', inputs, 45 * 8, 0x400, 0x400)
        second.write_bytes(first.read_bytes()[:8] + original.blocks[0].encoded + original.blocks[1].encoded + block(inputs))
        with self.assertRaisesRegex(ValueError, 'identity changed'):
            controller.script_for_case(Path(self.directory.name) / 'game/not-launched.exe', first, plan)
        seed = bytearray(original.blocks[1].decoded)
        third = save / 'Replay100.dat'
        struct.pack_into('<3I', seed, 4, 109, 3, 72)
        equipment = [1] + [-1] * 13
        struct.pack_into('<14i', seed, 1260, *equipment)
        third.write_bytes(first.read_bytes()[:8] + original.blocks[0].encoded + block(seed) + block(inputs))
        try:
            mixed = controller.make_batch_plan([first, second, third])
        except ValueError as error:
            self.fail(f'Three valid replay slots with independent seeds were rejected: {error}')
        self.assertEqual([r['replay_slot'] for r in mixed['rounds']], [24, 25, 100])
        self.assertEqual([r['round_id'] for r in mixed['rounds']], [1, 2, 3])
        final = mixed['rounds'][2]
        self.assertEqual((final['player_meka'], final['enemy_meka'], final['map'], final['equipment_ids']),
                         (109, 3, 72, equipment))
        self.assertEqual(final['seed_sha256'], hashlib.sha256(seed).hexdigest())
        self.assertEqual(final['replay_sha256'], hashlib.sha256(third.read_bytes()).hexdigest())
        with self.assertRaises(ValueError):
            controller.make_batch_plan([first, second, first])
        with self.assertRaises(ValueError):
            controller.make_batch_plan([first, second, self.path])
        struct.pack_into('<I', seed, 24, 3)
        third.write_bytes(first.read_bytes()[:8] + original.blocks[0].encoded + block(seed) + block(inputs))
        with self.assertRaisesRegex(ValueError, 'stopped enemy CPU'):
            controller.make_batch_plan([first, second, third])

    def test_batch_accepts_every_replay_slot_in_the_requested_order(self):
        data = self.path.read_bytes()
        paths = [self.path.with_name(f'Replay{slot:03d}.dat') for slot in range(100, 0, -1)]
        for path in paths:
            path.write_bytes(data)
        try:
            rounds = controller.make_batch_plan(paths)['rounds']
        except ValueError as error:
            self.fail(f'Batch of all 100 valid replay slots was rejected: {error}')
        self.assertEqual([r['replay_slot'] for r in rounds], list(range(100, 0, -1)))
        for invalid in ([], paths[:1], paths + [paths[0]]):
            with self.assertRaises(ValueError):
                controller.make_batch_plan(invalid)

    def test_prepare_batch_cli_preserves_all_requested_slots_with_one_preparation(self):
        root = Path(self.directory.name)
        runtime = root / 'target/bhe-playable-runtime'
        source = runtime / 'old-fixture'
        save = source / 'docs/GIGA/BALDRSKY_DIVEX/Save'
        save.mkdir(parents=True)
        case = runtime / 'frida-background-mixed'
        case.mkdir()
        (source / 'manifest.json').write_text(json.dumps({
            'exe_source': 'source.exe', 'pac_sources': ['source.pac'], 'base_dir': 'base', 'original_save': 'save'
        }), encoding='utf-8')
        for slot in (22, 24, 25):
            (save / f'Replay{slot:03d}.dat').write_bytes(self.path.read_bytes())
        argv = ['run.py', 'prepare-batch', '--case', case.name, '--from-case', source.name,
                '--replay', '24', '25', '22']
        with (patch.object(runtime_session, 'PROJECT_ROOT', root), patch.object(background_cli, 'RUNTIME_ROOT', runtime),
              patch.object(background_cli, 'prepare_case', return_value=case) as prepare,
              patch.object(sys, 'argv', argv), patch('sys.stdout', new_callable=io.StringIO),
              patch('sys.stderr', new_callable=io.StringIO) as errors):
            try:
                self.assertEqual(background_cli.main(), 0)
            except SystemExit as error:
                self.fail(f'Three-slot command exited {error.code}: {errors.getvalue()}')
        prepare.assert_called_once()
        plan = json.loads((case / 'background-plan.json').read_text(encoding='utf-8'))
        self.assertEqual([item['replay_slot'] for item in plan['rounds']], [24, 25, 22])

    def test_batch_wall_budget_accepts_slow_native_frames_and_still_expires(self):
        second = self.path.with_name('Replay023.dat')
        second.write_bytes(self.path.read_bytes())
        plan = controller.make_batch_plan([self.path, second])
        policy = (Path(__file__).resolve().parents[2] / 'driver/core/policy.js')
        script = r'''
const assert=require('node:assert/strict');
const {BackgroundReplayBatch:Batch}=require(process.argv[1]);
const plan=JSON.parse(process.argv[2]);
function playback() {
  const batch=new Batch(plan.rounds,0);let frame=0,now=0;
  const step=(extra={})=>batch.step({now,frame:++frame,nativeBusy:false,speed:1,loop:0,loopPending:0,
    flagsExited:false,trainingReady:true,canRecord:true,...extra});
  step({flagsExited:true});now+=16;step({recordingReady:true});now+=16;step({armed:true});
  return {batch,step,advance:ms=>{now+=ms;}};
}
const slow=playback();
// Case45 advanced continuously at about 18 native frames/s despite 1x mode.
// A slower host must still finish every real frame before sealing acceptance.
for(let counter=1;counter<=plan.rounds[0].frames;counter++) {
  slow.advance(60);assert.equal(slow.step({counter,active:1}),null);
}
assert.equal(slow.batch.results.length,0);
const clean={player:{active:-1,control:0},target:{active:-1,control:0},tama:0,script:0};
assert.equal(slow.step({sealed:{roundId:1},naturalEnd:clean}).kind,'terminal');
const stalled=playback();stalled.advance(plan.rounds[0].play_timeout_ms+1);
assert.throws(()=>stalled.step({counter:0,active:1}),/stage timeout: playing/);
assert.equal(stalled.batch.results.length,0);
assert.ok(Number.isFinite(plan.timeout_ms));
assert.ok(plan.timeout_ms>plan.rounds.reduce((total,round)=>total+round.play_timeout_ms,0));
'''
        result = subprocess.run(['node', '-e', script, str(policy), json.dumps(plan)], capture_output=True, text=True)
        self.assertEqual(result.returncode, 0, result.stderr[-2500:])

    def test_batch_waits_for_seal_and_exit_and_only_completes_after_the_planned_last_round(self):
        policy = (Path(__file__).resolve().parents[2] / 'driver/core/policy.js')
        script = r'''
const assert=require('node:assert/strict');
const {BackgroundReplayBatch:Batch}=require(process.argv[1]);
const allRounds=[24,25,100].map((slot,index)=>({round_id:index+1,replay_slot:slot,frames:120,play_timeout_ms:17000}));
const clean={player:{active:-1,control:0,heatRaw:12},target:{active:-1,control:0},tama:0,script:0};
function play(rounds) {
let frame=0;
const batch=new Batch(rounds,0);
const step=(extra={})=>batch.step({now:++frame*16,frame,nativeBusy:false,speed:1,loop:0,loopPending:0,
  trainingReady:true,canRecord:true,canExit:true,flagsExited:false,recordingReady:false,armed:false,sealed:null,...extra});
assert.equal(step({flagsExited:true}).command,155);
assert.equal(step({recordingReady:true}).loadSlot,24);
assert.equal(step({armed:true}).kind,'started');
assert.equal(step({counter:120,active:0}),null,'STOP before final simulation seal cannot finish the round');
assert.equal(step({sealed:{roundId:1},naturalEnd:clean}).kind,'terminal');
assert.equal(step().command,167);
assert.equal(step(),null,'the next replay must wait for real exit');
const first=step({flagsExited:true,exitClean:true});
assert.equal(first.kind,'round_complete');assert.equal(first.final,false);assert.equal(batch.results.length,1);
assert.equal(step({flagsExited:true}).command,155);
assert.equal(step({recordingReady:true}).loadSlot,25);
step({armed:true});step({sealed:{roundId:2},naturalEnd:clean});assert.equal(step().command,167);
const second=step({flagsExited:true,exitClean:true});
assert.equal(second.final,rounds.length===2);
if(rounds.length===3) {
  assert.equal(batch.stage,'training');
  assert.equal(step({flagsExited:true}).command,155);
  assert.equal(step({recordingReady:true}).loadSlot,100);
  assert.equal(step({armed:true}).kind,'started');
  assert.equal(step({sealed:{roundId:3},naturalEnd:clean}).kind,'terminal');
  assert.equal(step().command,167);
  assert.equal(step({flagsExited:true,exitClean:false}),null);
  assert.equal(step({flagsExited:true,exitClean:true}).final,true);
}
assert.equal(batch.stage,'complete');
assert.deepEqual(batch.results.map(r=>r.replaySlot),rounds.map(r=>r.replay_slot));
}
play(allRounds.slice(0,2));
play(allRounds);
assert.throws(()=>new Batch([allRounds[0],allRounds[1],{...allRounds[2],replay_slot:24}],0));
'''
        result = subprocess.run(['node','-e',script,str(policy)],capture_output=True,text=True)
        self.assertEqual(result.returncode,0,result.stderr[-2500:])

    def test_collect_all_continues_after_an_unclosed_middle_round_only_after_clean_exit(self):
        policy = (Path(__file__).resolve().parents[2] / 'driver/core/policy.js')
        script = r'''
const assert=require('node:assert/strict');
const {BackgroundReplayBatch:Batch}=require(process.argv[1]);
const clean={player:{active:-1,control:0},target:{active:-1,control:0},tama:0,script:0};
const residual={...clean,tama:4};
const rounds=[24,26,30].map((slot,i)=>({round_id:i+1,replay_slot:slot,frames:120,play_timeout_ms:17000}));
function run(collect) {
  const batch=new Batch(rounds,0,collect);let frame=0;
  const step=(change={})=>batch.step({now:++frame*16,frame,speed:1,loop:0,loopPending:0,
    nativeBusy:false,flagsExited:false,trainingReady:true,canRecord:true,canExit:true,...change});
  for(let i=0;i<3;i++) {
    assert.equal(step({flagsExited:true}).command,155);
    assert.equal(step({recordingReady:true}).loadSlot,rounds[i].replay_slot);
    assert.equal(step({armed:true}).kind,'started');
    assert.equal(step({sealed:{roundId:i+1},naturalEnd:i===1?residual:clean}).kind,'terminal');
    assert.equal(step().command,167);
    assert.equal(step({flagsExited:true,exitClean:false,exitState:residual}),null);
    assert.equal(step({flagsExited:true,exitClean:true,exitState:clean,trainingReady:false}),null);
    const result=step({flagsExited:true,exitClean:true,exitState:clean});
    assert.equal(result.result.naturallyClosed,i!==1);
    if(i===1&&!collect){assert.equal(batch.stage,'failed');assert.equal(result.final,false);return;}
    if(collect){assert.equal(result.result.exitState.tama,0);assert.equal(result.result.naturalEnd.tama,i===1?4:0);}
    assert.equal(result.final,i===2);
  }
  assert.deepEqual(batch.results.map(r=>r.naturallyClosed),[true,false,true]);
}
run(false);run(true);
'''
        result = subprocess.run(['node', '-e', script, str(policy)], capture_output=True, text=True)
        self.assertEqual(result.returncode, 0, result.stderr[-1700:])

    def test_collection_rejects_an_incomplete_snapshot_before_leaving_its_round(self):
        script = r'''
const assert=require('node:assert/strict');
const {BackgroundReplayBatch:Batch}=require(process.argv[1]);
const specs=[1,2].map(i=>({round_id:i,replay_slot:i,frames:120,play_timeout_ms:15000}));
const batch=new Batch(specs,0,true);
let frame=0;const step=s=>batch.step({frame:++frame,now:frame,speed:1,loop:0,loopPending:0,...s});
step({flagsExited:true,trainingReady:true,canRecord:true});step({recordingReady:true});step({armed:true});
assert.throws(()=>step({sealed:{roundId:1},naturalEnd:{tama:4,script:0}}),/snapshot/);
assert.equal(batch.index,0);assert.equal(batch.results.length,0);
'''
        result = subprocess.run(['node', '-e', script, str((Path(__file__).resolve().parents[2] / 'driver/core/policy.js'))], capture_output=True, text=True)
        self.assertEqual(result.returncode, 0, result.stderr[-1400:])

    def test_collection_cli_preserves_strict_plans_and_reports_distinct_exit_statuses(self):
        root = Path(self.directory.name)
        runtime = root / 'target/bhe-playable-runtime'
        source, case = runtime / 'seed', runtime / 'frida-background-collection'
        save = source / 'docs/GIGA/BALDRSKY_DIVEX/Save'
        save.mkdir(parents=True)
        case.mkdir()
        slots = [19, 25, 41]
        files = [save / f'Replay{i:03d}.dat' for i in slots]
        for path in files:
            path.write_bytes(self.path.read_bytes())
        (source / 'manifest.json').write_text(json.dumps({
            'exe_source':'source.exe','pac_sources':['source.pac'],'base_dir':'base','original_save':'save'
        }), encoding='utf-8')
        argv = ['run.py','prepare-batch','--case',case.name,'--from-case',source.name,'--collect-all','--replay',*map(str, slots)]
        with (patch.object(runtime_session, 'PROJECT_ROOT', root), patch.object(background_cli, 'PROJECT_ROOT', root),
              patch.object(background_cli, 'RUNTIME_ROOT', runtime), patch.object(background_cli, 'prepare_case', return_value=case),
              patch.object(background_cli, 'launch_case', return_value=0), patch.object(sys, 'argv', argv),
              patch('sys.stdout', new_callable=io.StringIO)):
            self.assertEqual(background_cli.main(), 0)
            plan = json.loads((case / 'background-plan.json').read_text(encoding='utf-8'))
            self.assertTrue(plan.pop('collect_all'))
            self.assertEqual(plan, controller.make_batch_plan(files))
            with patch.object(sys, 'argv', [*argv, '--compact']):
                self.assertEqual(background_cli.main(), 0)
                compact = json.loads((case / 'background-plan.json').read_text(encoding='utf-8'))
                self.assertEqual(compact, controller.make_batch_plan(files, collect_all=True, compact_rounds=[1, 2, 3]))
            rounds = [dict(replaySlot=i,naturallyClosed=True,lifecycleExited=True) for i in slots]
            state = dict(status='exited',exit_code=0,failure=None,background_rounds=rounds,
                         background_complete=True,all_rounds_naturally_closed=True)
            with patch.object(sys, 'argv', ['run.py','run','--case',case.name]):
                for code in (0,2,1):
                    if code==2:
                        rounds[1]['naturallyClosed']=False
                        state['all_rounds_naturally_closed']=False
                    if code==1:
                        state['failure']='background_batch_evidence_failed: observer gap'
                    (case / 'state.json').write_text(json.dumps(state), encoding='utf-8')
                    self.assertEqual(background_cli.main(),code)
                    report=json.loads((root/'target/bhe-background-tests'/f'{case.name}.json').read_text(encoding='utf-8'))
                    self.assertEqual(report['collection_complete'],code!=1)
                    self.assertEqual(report['all_rounds_naturally_closed'],{0:True,2:False,1:None}[code])
                    self.assertEqual(report['unclosed_replay_slots'],[] if code==0 else [25])

    def test_collection_receipt_separates_natural_end_from_exit_and_rejects_missing_evidence(self):
        numbers = (1, 2, 3)
        items = [dict(round_id=i, replay_slot=30+i, frames=120, replay_sha256=str(i)*64,
                      input_sha256='a'*64, seed_sha256='b'*64) for i in numbers]
        plan = {'mode':'replay_batch','collect_all':True,'rounds':items}
        clean = {'player':{'active':-1,'control':0},'target':{'active':-1,'control':0},'tama':0,'script':0}
        state = {}
        def apply(kind, **fields):
            runtime_session.apply_background_batch_event(state, dict(type=kind, **fields), plan)
        for item in items:
            i = item['round_id']
            identity = dict(roundId=i,replaySlot=30+i,replaySha256=str(i)*64,inputSha256='a'*64,seedSha256='b'*64)
            epoch = dict(startTick=200*i,startCounter=0,player='0x100',consumer='0x200')
            apply('replay_round_armed',epoch=epoch,**identity)
            sealed = {**identity,'epoch':epoch,'terminal':{'tick':200*i+120,'counter':120,'player':'0x100',
                      'consumer':'0x200','active':0},'valid':True,'inputFrames':120,'eventCount':0}
            apply('replay_round_sealed',**sealed)
            end = {**clean,'tama':4 if i==2 else 0}
            result = dict(roundId=i,replaySlot=30+i,observer=sealed,naturalEnd=end,naturallyClosed=i!=2)
            apply('background_round_natural_end',lifecycleExited=False,**result)
            for changed in ({'lifecycleExited':False,'exitState':clean},
                            {'lifecycleExited':True,'exitState':{**clean,'flagsExited':True,'trainingReady':True,'script':1}},
                            {'lifecycleExited':True,'exitState':{**clean,'flagsExited':False,'trainingReady':True}},
                            {'lifecycleExited':True,'exitState':{**clean,'flagsExited':True,'trainingReady':False}},
                            {'lifecycleExited':True,'exitState':clean,'naturalEnd':{'tama':4},'naturallyClosed':False},
                            {'lifecycleExited':True,'exitState':clean,'naturalEnd':{**end,'tick':777}}):
                with self.assertRaises(ValueError):
                    apply('background_round_complete',**{**result,**changed})
            apply('background_round_complete',lifecycleExited=True,exitState={**clean,'flagsExited':True,'trainingReady':True},**result)
        apply('background_complete',rounds=state['background_rounds'])
        self.assertTrue(state['background_complete'])
        self.assertEqual([r['naturalEnd']['tama'] for r in state['background_rounds']], [0,4,0])
        self.assertFalse(state['all_rounds_naturally_closed'])
        with self.assertRaisesRegex(ValueError, 'access.violation'):
            apply('exception',exceptionType='access-violation')
        with self.assertRaisesRegex(ValueError, 'observer gap'):
            apply('gameplay_observer_error',error='input frame missing')

    def test_batch_keeps_unclosed_natural_state_even_when_exit_cleans_objects(self):
        policy = (Path(__file__).resolve().parents[2] / 'driver/core/policy.js')
        script = r'''
const assert=require('node:assert/strict');
const {BackgroundReplayBatch:Batch}=require(process.argv[1]);
const batch=new Batch([{round_id:1,replay_slot:24,frames:120,play_timeout_ms:17000},{round_id:2,replay_slot:25,frames:120,play_timeout_ms:17000}],0);
let frame=0;const step=(extra={})=>batch.step({now:++frame*16,frame,nativeBusy:false,speed:1,loop:0,loopPending:0,
 trainingReady:true,canRecord:true,canExit:true,flagsExited:false,...extra});
step({flagsExited:true});step({recordingReady:true});step({armed:true});
step({sealed:{roundId:1},naturalEnd:{player:{active:-1,control:0},target:{active:-1,control:0},tama:2,script:0}});
assert.equal(step().command,167);
const result=step({flagsExited:true,exitClean:true});
assert.equal(result.final,false);assert.equal(result.result.naturallyClosed,false);
assert.equal(result.result.naturalEnd.tama,2);assert.equal(batch.stage,'failed');
assert.throws(()=>step({flagsExited:true}),/unclosed/);
const other=new Batch(batch.rounds,0);
assert.throws(()=>other.step({now:1,frame:1,speed:2,loop:0,loopPending:0}),/1x/);
'''
        result = subprocess.run(['node','-e',script,str(policy)],capture_output=True,text=True)
        self.assertEqual(result.returncode,0,result.stderr[-2500:])

    def test_single_replay_finishes_after_observed_enemy_ko_and_refuses_unknown_or_replaced_target(self):
        native = (Path(__file__).resolve().parents[2] / 'driver/core/native.js')
        script = r'''
const assert=require('node:assert/strict'),fs=require('node:fs'),vm=require('node:vm');
const text=fs.readFileSync(process.argv[1],'utf8');
const helpers=text.slice(text.indexOf('function bgActorResult('),text.indexOf('function bgBatchInitialized('));
const first=text.indexOf("} else if(bgStats.stage==='loading' && bgU8(0x870C9D)===1)"),last=text.indexOf('      if(bgExitStarted &&',first);
assert.ok(first>=0&&last>first);
const poll="function poll(){const now=100,sys={};if(false){"+text.slice(first,last)+"}";
function trial(scenario) {
  const player=0x214001a8,enemy=0x217a5650,manager=0x30000,unit=0x41000,playerUnit=0x42000,other=0x51000;
  let selected=enemy,enemyUnit=unit,active=1,counter=0,hp=180,removed=false,quit=null,exited=false;
  const events=[],commands=[],values=new Map([[0x879A5C,364],[player+0x158,playerUnit],[playerUnit+0x2c,107],
     [player+0x161c,2000],[unit+0x2c,27],[0x874EF4,68]]);
  class P {
    constructor(n){this.n=n;} add(n){return new P(this.n+Number(n));} sub(p){return new P(this.n-p.n);}
    isNull(){return this.n===0;} equals(p){return p instanceof P&&this.n===p.n;}
    toString(){return '0x'+this.n.toString(16);} toInt32(){return this.n|0;}
    readPointer(){return new P(this.readU32());} readByteArray(){return new ArrayBuffer(1);}
    readS32(){return this.readU32()|0;}
    readU32(){if(this.n<0x10000)throw Error('access violation accessing '+this.toString());
      if(removed&&this.n>=enemy&&this.n<enemy+0x1940)throw Error('departed target dereferenced');
      if(this.n===manager+0x144)return selected;
      if(this.n===enemy+0x158)return enemyUnit;
      if(this.n===enemy+0x161c)return hp>>>0;
      return values.get(this.n)??0;}
  }
  const ctx={backgroundPlan:{frames:510,player_meka:107,enemy_meka:27,input_sha256:'ok'},bgStats:{stage:'loading'},
     bgPointer:a=>new P(({0x86CF88:player,0x86CE14:manager,0x86F718:0x60000,0x86F71C:0x60000+510*8})[a]??0),
     bgGlobal:a=>new P(a),bgU32:a=>a===0x870CA0?counter:a===0x879A5C?364+counter:values.get(a)??0,
     bgU8:a=>a===0x870C9D?active:exited?0:1,Checksum:{compute:()=>'ok'},bgForeground:()=>new P(0),bgInitialForeground:'0x0',bgLastCombatSample:-1,
     bgExitStarted:0,bgEmit:(type,payload)=>events.push({type,...payload}),bgStatus:()=>{},bgQuit:n=>{quit=n;},
     bgButtonAvailable:cmd=>cmd===167,bgCommand:(_,cmd)=>commands.push(cmd),bgTemplateBatchMode:false};
  vm.createContext(ctx);vm.runInContext(helpers+poll,ctx);
  ctx.poll();
  counter=60;ctx.poll();
  if(scenario==='living'){
    hp=75;counter=510;active=0;ctx.poll();
    assert.equal(ctx.bgStats.result.targetPresent,true);assert.equal(ctx.bgStats.result.targetHp,75);
    assert.equal(ctx.bgStats.result.target.hp,75);assert.equal(ctx.bgStats.result.target.meka,27);
    ctx.poll();assert.deepEqual(commands,[167]);exited=true;ctx.poll();assert.equal(quit,0);return;
  }
  if(scenario==='unknown'||scenario==='replace'){selected=scenario==='unknown'?0:other;removed=true;active=0;counter=510;
    assert.throws(()=>ctx.poll(),/target|enemy/i);return;}
  if(scenario==='foreign-event'||scenario==='stale-event'){
    if(ctx.bheSingleReplayEnemyHp)ctx.bheSingleReplayEnemyHp({type:'combat_damage',role:'enemy',actor:new P(scenario==='foreign-event'?other:enemy).toString(),
       meka:27,hp:-205,tick:430,lastReplayFrame:66,lastReplayConsumer:'0x86f700',replayReadTick:430});
    selected=0;removed=true;counter=510;active=0;assert.throws(()=>ctx.poll(),/target|enemy/i);return;
  }
  counter=66;hp=-205;
  if(ctx.bheSingleReplayEnemyHp)ctx.bheSingleReplayEnemyHp({type:'combat_damage',role:'enemy',actor:new P(enemy).toString(),
       meka:27,hp:-205,tick:430,lastReplayFrame:66,lastReplayConsumer:'0x86f700',replayReadTick:430});
  hp=0;
  if(scenario!=='immediate'&&ctx.bheSingleReplayEnemyHp)ctx.bheSingleReplayEnemyHp({type:'combat_reaction_applied',role:'enemy',actor:new P(enemy).toString(),
       meka:27,hp:0,tick:430,lastReplayFrame:66,lastReplayConsumer:'0x86f700',replayReadTick:430});
  if(scenario!=='immediate'){counter=67;ctx.poll();counter=102;ctx.poll();}
  if(scenario==='revived'){counter=103;hp=17;ctx.poll();}
  if(scenario==='unit-replaced'){enemyUnit=other;assert.throws(()=>ctx.poll(),/identity|changed|replaced/);return;}
  removed=true;selected=0;counter=103;
  if(scenario==='revived'){assert.throws(()=>ctx.poll(),/target|enemy/i);return;}
  ctx.poll();
  if(scenario==='returns'){selected=enemy;removed=false;assert.throws(()=>ctx.poll(),/target|enemy/i);return;}
  counter=510;active=0;ctx.poll();
  assert.equal(ctx.bgStats.stage,'finishing');
  const end=ctx.bgStats.result;
  assert.equal(end.targetPresent,false);assert.equal(end.target,null);
  assert.equal(end.lastObservedTargetHp,scenario==='immediate'?-205:0);
  assert.equal(end.targetHp,null);assert.equal(end.playerHp,2000);
  assert.deepEqual(JSON.parse(JSON.stringify(end.targetFirstAbsent)),{tick:467,counter:103});
  ctx.poll();assert.deepEqual(commands,[167]);exited=true;ctx.poll();assert.equal(quit,0);
  assert.ok(events.some(e=>e.type==='background_complete'));
}
for(const s of ['parry27','living','immediate','unknown','foreign-event','stale-event','replace','unit-replaced','revived','returns'])trial(s);
'''
        result = subprocess.run(['node', '-e', script, str(native)], capture_output=True, text=True)
        self.assertEqual(result.returncode, 0, result.stderr[-2300:])

    def test_fc_raw_initial_and_natural_end_snapshots_read_each_actor_again(self):
        native = (Path(__file__).resolve().parents[2] / 'driver/core/native.js')
        script = r'''
const assert=require('node:assert/strict'),fs=require('node:fs'),vm=require('node:vm');
const source=fs.readFileSync(process.argv[1],'utf8');
const start=source.indexOf('function bgActorResult('),end=source.indexOf('function bgBatchInitialized(',start);
assert.ok(start>=0&&end>start);
const memory=new Map(),player=0x10000,target=0x20000,manager=0x30000,playerUnit=0x40000,targetUnit=0x50000;
class Pointer {
 constructor(value){this.value=value;}
 add(offset){return new Pointer(this.value+offset);}
 isNull(){return this.value===0;}
 readU32(){return (memory.get(this.value)??0)>>>0;}
 readS32(){return this.readU32()|0;}
 readPointer(){return new Pointer(this.readU32());}
}
for(const [address,value] of [[0x86CF88,player],[0x86CE14,manager],[manager+0x144,target],
 [player+0x158,playerUnit],[target+0x158,targetUnit],[playerUnit+0x2C,113],[targetUnit+0x2C,107],
 [player+0x1934,9999],[target+0x1934,20007],[player+0x1910,700],[target+0x1910,800],
 [0x879A5C,100],[0x870CA0,0]]) memory.set(address,value);
const context={bgPointer:address=>new Pointer(address).readPointer(),bgU32:address=>new Pointer(address).readU32()};
vm.createContext(context);vm.runInContext(source.slice(start,end),context);
let before=new Map(memory),initial=context.bgCombatSnapshot();assert.deepEqual(memory,before);
assert.equal(initial.player.meka,113);assert.equal(initial.target.meka,107);
assert.equal(initial.player.fcRaw,9999);assert.equal(initial.target.fcRaw,20007);
assert.equal(initial.player.heatRaw,700);assert.equal(initial.target.heatRaw,800);
memory.set(player+0x1934,19876);memory.set(target+0x1934,3456);
memory.set(0x879A5C,220);memory.set(0x870CA0,120);before=new Map(memory);
const naturalEnd=context.bgCombatSnapshot();assert.deepEqual(memory,before);
assert.equal(naturalEnd.player.fcRaw,19876);assert.equal(naturalEnd.target.fcRaw,3456);
assert.equal(naturalEnd.tick,220);assert.equal(naturalEnd.counter,120);
assert.equal(initial.player.fcRaw,9999);assert.equal(initial.target.fcRaw,20007);
'''
        result = subprocess.run(['node','-e',script,str(native)],capture_output=True,text=True)
        self.assertEqual(result.returncode,0,result.stderr[-3000:])

    def test_batch_arms_after_native_initialization_for_sync_and_async_map_loads(self):
        policy = (Path(__file__).resolve().parents[2] / 'driver/core/policy.js')
        script = r'''
const assert=require('node:assert/strict');
const {BackgroundReplayBatch:Batch}=require(process.argv[1]);
const rounds=[{round_id:1,replay_slot:24,replay_sha256:'1'.repeat(64),frames:120,play_timeout_ms:17000},
 {round_id:2,replay_slot:25,replay_sha256:'2'.repeat(64),frames:120,play_timeout_ms:17000}];
function loading() {
 const batch=new Batch(rounds,0);let frame=0;
 const step=(extra={})=>batch.step({now:++frame*16,frame,nativeBusy:false,speed:1,loop:0,loopPending:0,
   trainingReady:true,canRecord:true,canExit:true,flagsExited:false,armed:false,...extra});
 assert.equal(batch.initializationReturned({active:1,counter:0},()=>{throw Error('unplanned init armed');}),false);
 step({flagsExited:true});step({recordingReady:true});
 batch.loadEntered(24,'1'.repeat(64));return {batch,step};
}
const async=loading();let arms=0;
// A different map returns from load with no active replay; no NativeRunning remains.
assert.equal(async.step({active:0,counter:0}),null);
assert.equal(async.batch.initializationReturned({active:0,counter:0,nativeRunning:0},()=>arms++),false);
assert.equal(arms,0);assert.equal(async.batch.stage,'loading');
assert.equal(async.batch.initializationReturned({active:1,counter:0,nativeRunning:0},pending=>{
 assert.equal(pending.replaySha256,'1'.repeat(64));assert.equal(pending.roundId,1);arms++;
}),true);
assert.equal(async.step({armed:true}).kind,'started');
assert.equal(async.batch.initializationReturned({active:1,counter:0},()=>arms++),false);assert.equal(arms,1);
const sync=loading();let syncArms=0;
// Same-map initialization returns while the file can still be open in the outer load.
assert.equal(sync.batch.initializationReturned({active:1,counter:0,nativeRunning:1},pending=>{
 assert.equal(pending.replaySlot,24);assert.equal(pending.replaySha256,'1'.repeat(64));syncArms++;
}),true);
assert.equal(sync.step({armed:true}).kind,'started');assert.equal(syncArms,1);
const late=loading();
assert.throws(()=>late.batch.initializationReturned({active:1,counter:1},()=>{throw Error('late arm executed');}),/counter zero/);
const wrong=new Batch(rounds,0);wrong.stage='loading';
assert.throws(()=>wrong.loadEntered(25,'1'.repeat(64)),/identity/);
assert.throws(()=>wrong.loadEntered(24,'2'.repeat(64)),/identity/);
'''
        result = subprocess.run(['node','-e',script,str(policy)],capture_output=True,text=True)
        self.assertEqual(result.returncode,0,result.stderr[-2500:])

    def test_host_requires_every_planned_round_and_rejects_missing_events(self):
        rounds = [dict(round_id=i, replay_slot=23+i, frames=120, replay_sha256=str(i)*64,
                       input_sha256='a'*64, seed_sha256='b'*64) for i in (1, 2, 3)]
        plan = {'mode': 'replay_batch', 'rounds': rounds}
        state = {}
        apply = lambda payload: runtime_session.apply_background_batch_event(state, payload, plan)
        results = []
        for item in rounds:
            number = item['round_id']
            epoch = {'startTick': number*200, 'startCounter': 0, 'player': '0x100', 'consumer': '0x200'}
            identity = dict(roundId=number, replaySlot=item['replay_slot'], replaySha256=item['replay_sha256'],
                            inputSha256=item['input_sha256'], seedSha256=item['seed_sha256'])
            apply(dict(type='replay_round_armed', epoch=epoch, **identity))
            apply(dict(type='combat_damage', roundId=number, roundEventSeq=1, damage=81))
            sealed = dict(**identity, epoch=epoch, terminal=dict(tick=number*200+120, counter=120,
                          player='0x100', consumer='0x200', active=0), inputFrames=120, eventCount=1, valid=True)
            apply(dict(type='replay_round_sealed', **sealed))
            result = dict(roundId=number, replaySlot=item['replay_slot'], observer=sealed,
                          naturalEnd={'player': {'active': -1, 'control': 0}, 'target': {'active': -1, 'control': 0},
                                      'tama': 0, 'script': 0}, naturallyClosed=True, lifecycleExited=True)
            with self.assertRaises(ValueError):
                apply(dict(type='background_round_complete', **{**result, 'replaySlot': 99}))
            results.append(result)
            apply(dict(type='background_round_complete', **result))
            if number < len(rounds):
                self.assertFalse(state.get('background_complete', False))
                with self.assertRaises(ValueError):
                    apply(dict(type='background_complete', rounds=list(results)))
        apply(dict(type='background_complete', rounds=results))
        self.assertTrue(state['background_complete'])
        self.assertEqual([r['roundId'] for r in state['background_rounds']], [1, 2, 3])
        self.assertEqual([state['background_round_evidence'][str(i)]['events'] for i in (1, 2, 3)], [1, 1, 1])
        with self.assertRaises(ValueError):
            apply(dict(type='replay_round_armed', roundId=4))
        broken = {}
        runtime_session.apply_background_batch_event(broken, dict(type='replay_round_armed',
            roundId=1, replaySlot=24, replaySha256='1'*64, inputSha256='a'*64, seedSha256='b'*64,
            epoch={'startTick': 200, 'startCounter': 0, 'player': '0x100', 'consumer': '0x200'}), plan)
        with self.assertRaises(ValueError):
            runtime_session.apply_background_batch_event(broken, dict(type='combat_damage', roundId=1, roundEventSeq=2), plan)

    def test_com_alias_policy_rejects_notify_unknown_and_unregistered_objects(self):
        policy = (Path(__file__).resolve().parents[2] / 'driver/core/policy.js')
        script = r'''
const assert=require('node:assert/strict');
const {backgroundBufferQueryAllowed:allowed}=require(process.argv[1]);
assert.equal(allowed(true,'830721b0cd89d011af0800a0c925cd16'),false,'Notify is not a buffer');
assert.equal(allowed(true,'0000000000000000c000000000000046'),false,'IUnknown has no buffer vtable');
assert.equal(allowed(false,'49a425682475824d920f50e36ab3ab1e'),false,'shared QI address is not an object identity');
assert.equal(allowed(true,'49a425682475824d920f50e36ab3ab1e'),true);
assert.equal(allowed(true,'85fa9a278149ce11a5210020af0be560'),true);
'''
        result = subprocess.run(['node','-e',script,str(policy)],capture_output=True,text=True)
        self.assertEqual(result.returncode, 0, result.stderr[-2000:])

    def test_virtual_confirm_is_confined_to_the_normal_title_selector(self):
        policy = (Path(__file__).resolve().parents[2] / 'driver/core/policy.js')
        script = r'''
const assert=require('node:assert/strict');
const {backgroundTitleConfirmAllowed:allowed}=require(process.argv[1]);
const good={uiState:1,selectorMatches:true,visible:true,objectId:80,alreadyConfirmed:false};
assert.equal(allowed(good),true);
for(const change of [{uiState:128},{selectorMatches:false},{visible:false},{objectId:81},{alreadyConfirmed:true}])
  assert.equal(allowed({...good,...change}),false,JSON.stringify(change));
'''
        result = subprocess.run(['node','-e',script,str(policy)],capture_output=True,text=True)
        self.assertEqual(result.returncode, 0, result.stderr[-2000:])

    def test_failed_hook_installation_remains_retryable(self):
        policy = (Path(__file__).resolve().parents[2] / 'driver/core/policy.js')
        script = r'''
const assert=require('node:assert/strict');
const {backgroundAttachOnce:install}=require(process.argv[1]);
const registry=new Set(),listeners=[];let attempts=0;
assert.throws(()=>install(registry,listeners,'play',()=>{attempts++;throw Error('not installed');}));
assert.equal(registry.has('play'),false);
assert.equal(install(registry,listeners,'play',()=>{attempts++;return 'actual listener';}),true);
assert.equal(install(registry,listeners,'play',()=>{throw Error('duplicate');}),false);
assert.equal(attempts,2);assert.deepEqual(listeners,['actual listener']);
'''
        result = subprocess.run(['node','-e',script,str(policy)],capture_output=True,text=True)
        self.assertEqual(result.returncode, 0, result.stderr[-2000:])


if __name__ == '__main__':
    unittest.main()
