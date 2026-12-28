"""Read the original BHE scripts and check the fixed DX mirrors. Never run or rewrite the game.

python -B tools/bfe_delivery/verify_bhe_mirrors.py
python -B tools/bfe_delivery/verify_bhe_mirrors.py --compiled target/.../assets
"""
import argparse
from collections import defaultdict
import io
import json
from pathlib import Path
import struct

from nightmare_assets import MUSIC, ROOT
from pac import require


RES = ROOT / "src/main/resources"
BHE = RES / "game/bhe"
SLOTS = (9, 16, 19, 25, 27, 29, 35, 36, 47, 48, 51, 52, 59, 61, 64, 67, 68)
EXTRA = "Tsukuyomi Yuri Freja Nagi Misaki Naoto Katou Wilhelm Motoki Sou".split()


def integer(stream):
    return struct.unpack("<i", stream.read(4))[0]


def string(stream):
    end = stream.getvalue().index(0, stream.tell())
    return stream.read(end - stream.tell() + 1)[:-1].decode("cp932")


def registry(path, maps=False):
    """BHE map groups store five-word items and a separate paired page array."""
    stream = io.BytesIO(path.read_bytes())
    rows = {}
    for index in range(integer(stream)):
        if not integer(stream):
            continue
        name, code = string(stream), string(stream)
        if maps:
            name = string(stream)
            integer(stream)
            stream.seek(20 * integer(stream), 1)
            for width in (8, 4, 4):
                for _ in range(integer(stream)):
                    stream.seek(width * integer(stream), 1)
        rows[index] = name
    require(stream.tell() == len(stream.getvalue()), f"Unrecognized group layout in {path}")
    return rows


def script(path):
    stream = io.BytesIO(path.read_bytes())
    stream.seek(8 * integer(stream), 1)
    count = integer(stream)
    require(0 < count <= 200_000, f"Unexpected instruction count in {path}")
    code = list(struct.iter_unpack("<ii", stream.read(count * 8)))
    return code, [string(stream) for _ in range(integer(stream))]


def expression(code, local, strings):
    """Only the fixed BHE arena, deployment, buff, and BGM argument expressions."""
    args, stack = [], []
    value = saved = None
    for op, arg in code:
        if op == 0:
            value = arg
        elif op == 4 and arg == 0:
            stack.append(value)
        elif op == 6 and arg == 1:
            saved = stack.pop()
        elif op == 8 and arg == 0:
            value = local[value]
        elif op == 9:
            value = saved + value
        elif op == 10:
            value = saved - value
        elif op == 11:
            value = saved * value
        elif op == 5:
            require(arg in (0, 1) and value is not None, "Invalid native argument")
            args.append(strings[value] if arg else value)
        else:
            raise ValueError(f"Unverified BHE argument opcode {op}")
    require(not stack, "Unbalanced BHE expression")
    return args


def bhe_calls(path):
    code, strings = script(path)
    start = code.index((27, 1002)) + 1
    local = {}
    for position in (start, start + 4):
        op, value = code[position]
        store, address = code[position + 1]
        require(op == 0 and store == 14, f"Expected constant coordinates in {path}")
        local[address] = value
    calls = defaultdict(list)
    line = bank = 0
    for pc, (op, value) in enumerate(code):
        if op == 27:
            bank = value
        if op == 44:
            line = pc + 1
        if op != 7 or bank not in (1002, 100):
            continue
        native = value & 65535
        require(native not in (586, 726, 727), f"Unexpected reserved enemies in {path}")
        if native in (408, 419, 423, 561, 571, 611, 643, 644, 721, 730, 732, 736):
            args = expression(code[line:pc], local, strings)
            require(len(args) == value >> 16, f"Invalid call at {path}:{pc}")
            calls[native].append(args)
    return calls


def general_health(code):
    # EXE 6F3740 maps level 4 and the script's enemy parameter 18 to level 10.
    # Row 10 at 948A48 gives 130 percent. Both BHE base health and DX #567 use 10 HP units.
    stream = io.BytesIO((BHE / "mek" / (code.lower() + ".mek")).read_bytes())
    stream.seek(integer(stream))
    for _ in range(5):
        stream.seek(stream.getvalue().index(0, stream.tell()) + 1)
    stream.seek(5 * 4, 1)
    return integer(stream) * 130 // 100


def dx_calls(path):
    code, strings = script(path)
    fields = {160, 385, 393, 486, 506, 515, 553, 567, 572, 585, 586, 601, 645, 651, 663, 671, 673, 677}
    calls = defaultdict(list)
    for pc, (op, value) in enumerate(code):
        if op == 7 and value & 65535 in fields:
            args = expression(code[pc - 2 * (value >> 16):pc], {}, strings)
            require(len(args) == value >> 16, f"Unexpected DX call at {path}:{pc}")
            calls[value & 65535].append(args)
    return calls


def verify_row(row, name, maps, units, targets, compiled):
    stage = row["stage"]
    number = stage["slot"]
    # Several BHE stages have stale alternate scripts. Follow the master string table.
    require(name.startswith(f"Hell{number:03}："), f"Unexpected BHE script name {name}")
    calls = bhe_calls(BHE / "bin" / (name.lower() + ".bin"))
    require(calls[561] == [[maps[stage["mapId"]], 0, 1]], f"Wrong map {name}")
    require(len(calls[419]) == 1 and stage["bgm"] == MUSIC[calls[419][0][0]], f"Wrong opening music {name}")
    opening = stage["opening"]
    require(len(opening) + 1 == len(calls[611]) == len(row["placements"]) and not stage["waves"],
            f"Wrong deployment count {name}")
    require(stage["playerEnergy"] == 0 and stage["enemyAttackPercent"] == 100, f"Wrong starting settings {name}")
    cx, cy = stage["centerX"], stage["centerY"]
    for index, (entry, placement) in enumerate(zip(calls[611], row["placements"], strict=True)):
        slot, team, mech, difficulty, x, y, z, angle = entry
        require(placement == dict(height=z, angle=angle), f"Wrong direction/height {name}:{index}")
        if not index:
            require(entry[:6] == [0, 1, -1, 16, cx, cy + 400], f"Wrong selected player position {name}")
            continue
        require((slot, team, difficulty) == (47 + index, 2, 18), f"Unexpected original slot {name}:{index}")
        if number == 68 and index in (1, 6):
            require(mech == 61, "Unexpected Hell Gate flank")
            actor, hp = (121, 900) if index == 1 else (122, 950)
        else:
            actor, hp = targets[units[mech]], general_health(units[mech])
        require(opening[index - 1] == dict(mekaId=actor, x=x - cx, y=y - cy, health=hp, energy=0),
                f"Wrong enemy at {name}:{index}")
    voice = row["voiceSlot"]
    require(calls[643] == ([] if voice == -1 else [[voice + 47, 1]]), f"Wrong Ayayaka voice {name}")
    require(row["buffs"] == [[slot - 47, prop, delta] for slot, prop, delta in calls[644]], f"Wrong buffs {name}")
    require(all(obj[1:3] == [8, 148] for obj in calls[571]), f"Unmapped object {name}")
    require(row["objects"] == [[obj[0], 8, 107, *obj[3:]] for obj in calls[571]], f"Wrong ROADARK slots {name}")
    if number == 67:
        require(calls[408][0][:3] == [0, name + ".bin", 100]
                and calls[730][-2:] == [[60, 8, 7, 2, -999, -999], [61, 8, 7, 1, -999, -999]]
                and calls[736] == calls[732] == [[60], [61]] and calls[423] == [[20, 50], [18, 50]],
                "Unexpected BHE three-Misaki callback")
    if compiled:
        live = dx_calls(compiled / f"HellEX{number:03}.bin")
        require(live[506] == [[stage["mapId"], 0, 1]] and live[385] == [[stage["bgm"], 100, 0, 100, 0]],
                f"Wrong compiled environment {name}")
        require(live[515] == row["objects"] and live[586] == row["buffs"], f"Wrong compiled modifiers {name}")
        require(live[585] == ([] if voice == -1 else [[voice, 1]]), f"Wrong compiled voice slot {name}")
        if number == 51:
            cast = [[1, 30], [2, 30], [3, 30]]
            require(live[651] == cast and live[645] == [[0, 30], *cast], f"Wrong entrance effects {name}")
        expected = [[0, 1, -1, 16, cx, cy + 400]]
        expected += [[slot, 2, e["mekaId"], 10, cx + e["x"], cy + e["y"]] for slot, e in enumerate(opening, 1)]
        for deployed, pos in zip(expected, row["placements"], strict=True):
            deployed.extend([pos["height"], pos["angle"]])
        require(live[553] == expected, f"Wrong compiled positions {name}")
        # BHE #721 and DX #663 both wait for a real landing. A ground
        # opening cannot satisfy a leave-ground followed by a touch-down.
        land = [[i, -300 if i else -200, -999] for i, unit in enumerate(expected) if unit[6] > 0]
        waits = [[0 if row == [0] else row[0] - 47] for row in calls[721]]
        require(live[601] == land and live[663] == waits and live[486] == [[]]
                and all(slot[0] in {a[0] for a in land} for slot in waits), f"Invalid landing wait {name}")
        require(live[567] == [[i, e["health"]] for i, e in enumerate(opening, 1)]
                and live[572] == [[i, 0] for i in range(len(expected))], f"Wrong compiled health/energy {name}")
        if number == 67:
            require(live[671][-2:] == [[60, 8, 7, 2, 0, -1], [61, 8, 7, 1, 0, -1]]
                    and live[160] == [[0, "HellEX067.bin", 110, -1, -1] + [99999] * 8]
                    and live[677] == live[673] == [[60], [61]]
                    and live[393] == [[MUSIC[track], timing] for track, timing in calls[423]],
                    "Wrong compiled score changes")


def verify(compiled=None):
    rows = json.loads((RES / "stage/bhe-mirrors.json").read_bytes())
    require(tuple(row["stage"]["slot"] for row in rows) == SLOTS, "Missing or reordered BHE mirror")
    _, dispatch = script(BHE / "bin/hell.bin")
    units = registry(BHE / "grp/mekagroup.grp")
    dx = registry(RES / "game/bsdx/grp/MekaGroup.grp")
    require(len(dx) == 103, "Wrong original DX unit registry")
    targets = {code: key for key, code in dx.items()} | {name: index for index, name in enumerate(EXTRA, 104)}
    indexes = {"bhe_" + name.casefold(): index for index, name in registry(BHE / "grp/mapgroup.grp", True).items()}
    maps = {}
    for line in (RES / "stage/maps.tsv").read_text(encoding="utf-8").splitlines():
        ident, resource, *_ = line.split("\t")
        if resource.casefold() in indexes:
            maps[int(ident)] = indexes[resource.casefold()]
    for row in rows:
        verify_row(row, dispatch[row["stage"]["slot"] + 2], maps, units, targets, compiled)
    return dict(stages=len(rows), opponents=sum(len(row["stage"]["opening"]) for row in rows),
                modifiers=sum(len(row["buffs"]) for row in rows), objects=sum(len(row["objects"]) for row in rows),
                voiceChanges=sum(row["voiceSlot"] >= 0 for row in rows), compiled=compiled is not None)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--compiled", type=Path, help="Optional directory containing the emitted HellEXnnn.bin files")
    print(json.dumps(verify(parser.parse_args().compiled)))
