"""One explicit JS dependency order for all isolated gameplay controllers."""
import json

from . import driver_source


def components(config):
    mode = config.get('mode')
    stages = mode == 'hell_stages'
    hell = mode == 'hell_friendlies'
    survival = stages and 'survival' in config
    yield 'core/policy.js'
    if mode == 'menu_preview':
        yield 'preview/preview.js'
    if mode == 'create_template' and 'training_opponent' in config:
        yield 'preview/opponent.js'
    yield 'core/native.js'
    if config.get('initializer_arms'):
        yield 'preview/initializer.js'
    if mode == 'replay_batch' and any(
            r['player_meka'] == 113 and (r['equipment_ids'][13] == 136 or r['equipment_ids'][9:12] == [34, 137, 138])
            for r in config['rounds']):
        yield 'observers/sou_fei.js'
    if hell or stages:
        yield 'battle/hell.js'
    if stages:
        if 'camera' in config:
            if not survival:
                yield 'battle/camera_menu.js'
            yield 'observers/combat_camera.js'
            if config['camera'] == 'edge':
                yield 'battle/air_trial.js'
        if 'upgrades' in config:
            yield 'battle/upgrade.js'
        if 'quickExit' in config:
            yield 'battle/stage_option.js'
        if 'replay_slot' in config:
            yield 'battle/stage_replay.js'
        if not survival:
            yield 'observers/opening_camera.js'
            yield 'battle/nightmare_waves.js'
        if config.get('waveTrial') or config.get('scoreTrial'):
            yield 'battle/wave_trial.js'
        yield 'battle/survival.js' if survival else 'battle/stage.js'
    if hell or config.get('bfe_voice_groups') or config.get('initializer_voice_groups'):
        yield 'preview/voice.js'


def render(config):
    prelude = '(function(){\nconst backgroundPlan=' + json.dumps(config) + ';\n'
    return prelude + ''.join(driver_source(name) + '\n' for name in components(config)) + '})();\n'
