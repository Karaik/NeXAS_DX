"""Battle camera trials, never combined with replay recording or paid-shop inputs."""
from bhe_background_test import stage, survival

MASKS = {"default": 0, "wide": 3, "wider": 5, "groupOff": 4,
         "combined": 13, "air": 8, "edge": 8, "off": 0, "restart": 0}


def make_plan(path, slot, player, frames, mode):
    if mode == "survival":
        plan = survival.make_plan([player], frames)
    else:
        plan = stage.load_plan(path, [slot], frames, [player], 100)
    return checked_plan(dict(plan, camera=mode))


def checked_plan(plan):
    mode = plan.get("camera")
    base = {k: v for k, v in plan.items() if k != "camera"}
    if mode == "survival":
        expected = survival.checked_plan(base)
    else:
        stage.require(mode in MASKS, "Unknown camera combination")
        expected = stage.checked_plan(base)
        stage.require(len(expected["stages"]) == 1 and 90 <= expected["frames"] <= 3600
                      and not {"quickExit", "scoreTrial", "waveTrial", "replay_slot"}.intersection(expected),
                      "Use one bounded encounter and no other trial mode")
        item = expected["stages"][0]
        stage.require(item["row"] == item["slot"] + 99 and item["player"] is not None, "Missing Hell selection")
        if mode == 'edge':
            stage.require(item['slot'] == 113 and item['mapId'] == 510 and item['player'] == 0
                          and [e['mekaId'] for e in item['opening']] == [3, 13, 120, 11],
                          'The north-edge input trial uses Kou in PS2 Hell 13 only')
    return dict(expected, camera=mode)
