"""Independent check of the two supported HellEX135 layouts. No game is started."""
from collections import defaultdict
import struct

from campaign.binary import uint
from pac import require


def _calls(script):
    count = uint(script, 4)
    require(uint(script, 0) == 0 and 0 < count <= (len(script) - 8) // 8, "Truncated HellEX135")
    ops = list(struct.iter_unpack("<ii", script[8:8 + 8 * count]))
    calls = defaultdict(list)
    for i, (op, word) in enumerate(ops):
        kind, arity = word & 0xFFFF, word >> 16
        if op != 7 or kind not in {258, 385, 506, 541, 542, 553, 567, 572, 573, 586}:
            continue
        first = i - 2 * arity
        require(0 < arity <= 8 and first >= 0 and all(ops[k][0] == 0 and ops[k + 1] == (5, 0)
                for k in range(first, i, 2)), f"HellEX135 nonconstant call {kind}")
        calls[kind].append(tuple(ops[k][1] for k in range(first, i, 2)))
    return calls


def verify_finale(stage, script):
    """Custom formations remain independent. Check the original and V3 rows by enemy order."""
    opening = stage.get("opening", ())
    actors = [enemy["mekaId"] for enemy in opening]
    v3 = actors == [122, 114, 125]
    if (stage["slot"] != 135 or stage["mapId"] != 509 or stage.get("waves")
            or not v3 and actors != [114, 122, 125]):
        return
    calls = _calls(script)
    profiles = [0, 0, 3] if v3 else [3, 3, 3]
    loads = [(actor, 127, cpu, -1) for actor, cpu in zip(actors, profiles, strict=True)]
    require(calls[541] == calls[542] == loads and calls[573] == list(enumerate(profiles, 1)),
            "HellEX135 load, unload or selected AI differs")
    require(calls[506] == [(509, 0, 1)] and calls[385] == [(stage["bgm"], 100, 0, 100, 0)],
            "HellEX135 map or music differs")
    x, y = stage["centerX"], stage["centerY"]
    player = (0, 1, -1, 16, x, y + 400, 1000, 180)
    enemies = [(i, 2, e["mekaId"], 10, x + e["x"], y + e["y"], 3000, 0) for i, e in enumerate(opening, 1)]
    require(calls[553] == [player, *enemies] and calls[567] == [(i, e["health"]) for i, e in enumerate(opening, 1)]
            and calls[572] == [(0, stage["playerEnergy"])] + [(i, e["energy"]) for i, e in enumerate(opening, 1)],
            "HellEX135 deployment, CPU level, life or starting energy differs")
    modifiers = []
    if v3:
        modifiers = [(7, 20), (8, 20), (9, 20), (10, 20), (11, 10), (12, 40)]
        require(calls[258][2:4] == [(0, 200, 200, 400, 300, 0), (100, 186, 186, 400, 300, 0)],
                "HellEX135 V3 camera differs")
    delta = stage.get("enemyAttackPercent", 100) - 100
    if delta:
        modifiers.extend(((3, delta), (4, 100 if not v3 and delta == 47 else delta)))
    require(calls[586] == [(i, kind, value) for i in (1, 2, 3) for kind, value in modifiers],
            "HellEX135 movement, speed or damage modifiers differ")
