"""Read the native stage list and dispatch table without loading a game."""
import struct

from campaign.binary import uint
from campaign.force_finale import verify_finale
from pac import require

BASE_STAGES = 100


def stage_files(keys):
    """Infer a contiguous project from its actual member names.

    Old receipts have 20 levels. Current campaigns and editor exports can
    contain more. Never accept a missing script or an unrelated Hell entry.
    """
    actual = {name for name in keys if name.startswith("hellex") and name.endswith(".bin")}
    require(1 <= len(actual) <= 156, "Unexpected number of HellEX scripts")
    expected = {f"hellex{i:03}.bin" for i in range(1, len(actual) + 1)}
    require(actual == expected, "Nonconsecutive HellEX stage names")
    return expected | {"hell.bin", "hellconfig.dat"}


def menu_offset(assets, project=None):
    """Resolve the actual project count separately from the original 100."""
    count_extra = len(stage_files(assets)) - 2
    slots = range(1, count_extra + 1)
    menu = assets["hellconfig.dat"]
    header = struct.pack("<24I", 23, 1, *([2] * 21), 1)
    require(menu.startswith(header), "Wrong HellConfig.dat schema")
    rows = []
    pos = len(header)
    while pos < len(menu):
        end = menu.index(0, pos)
        title = menu[pos:end]
        level, area = uint(menu, end + 1), uint(menu, end + 5)
        # 53D0C0 preloads only the Meka.dat list. The four story variants
        # are valid in battle but 53FBC0 cannot display their names, even
        # on a concealed (negative) slot. Check the packed menu independently.
        types = struct.unpack_from("<8i", menu, end + 9)
        require(all(unit == -999 or 0 <= abs(unit) < 127 and abs(unit) not in (10, 20, 23, 49)
                    for unit in types), f"Unavailable preview unit in Hell row {len(rows) + 1}")
        pos = end + 1 + 21 * 4
        end = menu.index(0, pos)
        rows.append((title, level, area, menu[pos:end]))
        pos = end + 1
    require(len(rows) == BASE_STAGES + count_extra or len(rows) == BASE_STAGES and count_extra <= BASE_STAGES,
            "Unexpected HellConfig.dat stage count")
    offset = BASE_STAGES if len(rows) > BASE_STAGES else 0
    dispatch = assets["hell.bin"]
    pos = 8 + uint(dispatch, 4) * 8
    count = uint(dispatch, pos)
    require(count == len(rows) + 3, "Hell.bin and HellConfig.dat counts differ")
    names = dispatch[pos + 4:].split(b"\0", count)
    require(len(names) == count + 1, "Truncated Hell.bin strings")
    if project is not None:
        stages = project["stages"]
        require(len(stages) == count_extra and {s["slot"] for s in stages} == set(slots),
                f"Expected project stages numbered 1..{count_extra}")
        for stage in stages:
            row = offset + stage["slot"] - 1
            require(rows[row] == (stage["title"].encode("cp932"), stage["level"], stage["mapId"],
                                  stage["description"].encode("cp932")), f"Project differs at row {row + 1}")
            if offset == BASE_STAGES and stage["slot"] == 135:
                verify_finale(stage, assets["hellex135.bin"])
    for slot in slots:
        name = f"HellEX{slot:03}"
        row = offset + slot - 1
        require(names[row + 3] == name.encode("ascii"), f"Missing dispatch for {name}")
        script = assets[name.casefold() + ".bin"]
        require(0 < uint(script, 4) <= (len(script) - 8) // 8, f"Truncated stage {name}")
    return offset
