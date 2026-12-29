"""Ordinary DiveX Survival only. Build three overlay tables, never edit a game or save.

The combat generator is 602EF0 (mode 1), separate from the mode 3 ES quest.
Its caller reads the selected player from the same 94-button selector as Hell.
"""
from contextlib import ExitStack
from pathlib import Path
import struct

from pac import Archive, require
from prepare_named import checked
import named
from roster import ACTORS, COUNT, ORIGINAL, VISIBLE


MAIN = 'SurvivalMekaMain.dat'
ZAKO = 'SurvivalMekaZako.dat'
MAPS = 'SurvivalMap.dat'
MEMBERS = (MAIN, ZAKO, MAPS)
RESOURCES = Path(__file__).resolve().parents[3] / 'src/main/resources'
GATES = {506, 507}

# 601AE0 filters the fifth column, then 601EB0 checks cost + CPU level.
# Retain the sixth field of a stock pilot in the corresponding strength range.
# These are ordinary CPU 0 opponents with one copy each, never the Hell AI.
# The two Leviathans enter the expensive end of the main pool.
COSTS = (
    (103, 19, 9), (104, 20, 9), (105, 19, 9), (106, 20, 9),
    (107, 22, 11), (109, 22, 11), (110, 23, 11), (112, 24, 11),
    (119, 25, 12), (120, 25, 12), (111, 28, 14), (108, 30, 15),
    (116, 28, 14), (117, 30, 15), (118, 30, 15), (115, 40, 18),
    (123, 40, 18), (124, 40, 18), (125, 40, 18), (126, 40, 18),
    (113, 45, 20), (114, 45, 20), (121, 50, 22), (122, 57, 25),
)


def header(width):
    return struct.pack(f'<{width + 1}i', width, *([2] * width))


def rows(data, width):
    start = header(width)
    record = struct.Struct(f'<{width}i')
    require(data.startswith(start) and len(data) > len(start) and not (len(data) - len(start)) % record.size,
            f'Invalid Survival {width}-column integer table')
    return list(record.iter_unpack(data[len(start):]))


def _encode(values, width):
    record = struct.Struct(f'<{width}i')
    return header(width) + b''.join(record.pack(*row) for row in values)


def _arenas(include_gates, include_force=False):
    table = (RESOURCES / 'stage/maps.tsv').read_text(encoding='utf-8-sig')
    entries = {}
    for line in table.splitlines():
        if line.strip():
            code, resource, _, _ = line.split('\t')
            index = int(code)
            if include_force and 509 <= index <= 513:
                require(index not in entries and resource.lower().startswith('bfe_'), 'Invalid BFE arena')
                entries[index] = resource.casefold()
            if 372 <= index <= 507 and (index not in GATES or include_gates):
                require(index not in entries and resource.lower().startswith('bhe_'), 'Invalid Survival arena')
                entries[index] = resource.casefold()
    require(len(entries) == (114 if include_gates else 112) + 5 * include_force and 373 in entries,
            'Incomplete BHE arena catalog')
    return dict(sorted(entries.items()))


def _campaign(stock, include_gates, include_force=False):
    main, zako = rows(stock[MAIN], 6), rows(stock[ZAKO], 6)
    maps = rows(stock[MAPS], 1)
    require((len(main), len(zako), len(maps)) == (24, 86, 373), 'Expected original 1.08 Survival tables')
    # Insert four at a time because the original filters use row % 2 and
    # row % 4. Every stock candidate keeps its order and modulo position.
    for block, position in reversed(list(enumerate((6, 10, 14, 18, 22, 24)))):
        main[position:position] = [(actor, 0, 0, 1, cost, last)
                                   for actor, cost, last in COSTS[4 * block:4 * block + 4]]

    # The first six floors use the even cost >= 8 Zako list on 1, 4 and 6.
    # Row 18 places Akao in the third such slot (19 + 3 = 22), leaving the
    # stock opening intact. The remaining pilots also join the late Zako pool.
    zako[18:18] = [(actor, 0, 0, 1, cost, last) for actor, cost, last in COSTS[:4]]
    zako.extend((actor, 0, 0, 1, 100 + min(cost, 40), last) for actor, cost, last in COSTS[4:])

    # The native map index is (zero-based floor // 5) % row count. Simple
    # tail append would postpone the first BHE map until floor 1866.
    arenas = list(_arenas(include_gates, include_force))
    if include_force:
        # BFE must be reachable in an ordinary run. Sorting by map ID puts
        # all five at floors 2361+ instead. Preserve each DX/BHE subsequence
        # and place one PS2 field after the first BHE field, then every fourth
        # imported field. Start with Hell 35 (509) on floor 26.
        for i, key in enumerate(range(509, 514)):
            arenas.remove(key)
            arenas.insert(1 + 4 * i, key)
    additions = {i * len(maps) // len(arenas): (key,) for i, key in enumerate(arenas)}
    rotation = []
    for i, row in enumerate(maps):
        rotation.append(row)
        if i in additions:
            rotation.append(additions[i])
    return {MAIN: _encode(main, 6), ZAKO: _encode(zako, 6), MAPS: _encode(rotation, 1)}


def compile_tables(current, include_gates, include_force=False):
    """Allow clean 1.08 or our complete prior rotation. Reject mixed or unrelated edits."""
    stock = {name: (RESOURCES / 'game/bsdx/dat' / name).read_bytes() for name in MEMBERS}
    result = _campaign(stock, include_gates, include_force)
    require(current == stock or current == result or current == _campaign(stock, True) or current == _campaign(stock, False),
            'Changed or incomplete Survival tables. Keep the existing game untouched.')
    return result


def check_spawn(data, name):
    """Match 45FE90 then 6033A0: use the second point group and place both sides at X ±50."""
    require(data.startswith(b'MAPDATA') and b'\0' in data, f'Invalid map header: {name}')
    pos = data.index(0) + 1
    require(pos + 8 <= len(data), f'Truncated map: {name}')
    width, height = struct.unpack_from('<II', data, pos)
    start = pos + 8
    pos = start + width * height * 10

    def first(fmt):
        nonlocal pos
        require(pos + 4 <= len(data), f'Truncated map metadata: {name}')
        count, = struct.unpack_from('<I', data, pos)
        pos += 4
        offset = pos
        pos += count * struct.calcsize(fmt)
        require(pos <= len(data), f'Truncated point group: {name}')
        return struct.unpack_from(fmt, data, offset) if count else None

    left, top, right, bottom = first('<4i') or (0, 0, width * 16, height * 16)
    first('<2i')
    x, y = first('<2i') or (width * 8, height * 8)
    for world_x in (x - 50, x + 50):
        require(0 <= world_x < width * 16 and 0 <= y < height * 16
                and left <= world_x < right and top <= y < bottom, f'Survival spawn outside {name}')
        loc = start + 10 * (y // 16 * width + world_x // 16) + 8
        flag = data[loc] | data[loc + 1] << 4
        require(flag in (0, 1, 2, 4), f'Unsupported Survival spawn tile in {name}: {flag}')
    return x, y


def _check_roster(read):
    selected, pilots = rows(read('SelectMekaMenu.dat'), 3), rows(read('MekaPilot.dat'), 1)
    require([r[0] for r in selected[VISIBLE:VISIBLE + len(ACTORS)]] == list(range(ORIGINAL, COUNT))
            and [r[0] for r in pilots[VISIBLE:]] == list(range(ORIGINAL, COUNT)), 'Missing Survival player slots')
    costs = rows(read('BQMekaMemory.dat'), 1)
    require(len(costs) == COUNT and all(row[0] > 0 for row in costs[ORIGINAL:]), 'Missing preload budget')
    for actor in ACTORS:
        mek = read(actor + '.mek')
        require(len(mek) >= 24, f'Truncated MEK for {actor}')
        ai, voice = struct.unpack_from('<II', mek, 12)
        require(ai + 4 < voice <= len(mek) and struct.unpack_from('<I', mek, ai)[0] > 0,
                f'Missing AI for {actor}')
        fields = mek[ai + 4:voice].split(b'\0', 2)
        require(len(fields) == 3 and fields[1] == b'DEFAULT' and len(fields[2]) >= 4
                and struct.unpack_from('<I', fields[2])[0] > 0, f'Missing default AI for {actor}')


def collect(game: Path, *, include_gates=None) -> dict[str, bytes]:
    """Read the effective mounted inputs. A joint build may add both gate assets in the same 05."""
    from campaign.maps import map_rows, radar_hashes

    game = checked(Path(game))
    with ExitStack() as stack:
        layers = {}
        order = [named.CONFIG, *named.ORIGINAL, *named.RENAMES.values(), named.VOICE, named.PATCH]
        for name in order:
            path = checked(game / name)
            if name == named.VOICE and not path.exists():
                continue
            archive = Archive(path, stack)
            layers.update(dict.fromkeys(archive.members, archive))

        def read(name):
            key = name.casefold()
            require(key in layers, f'Missing mounted member {name}')
            return layers[key].read(key)

        _check_roster(read)
        catalog = {index: resource for index, resource, _, _ in map_rows(read('MapGroup.grp'))}
        gates = [f'r_{catalog[k]}.spm' in layers for k in sorted(GATES)]
        require(all(gates) or not any(gates), 'Incomplete Hell Gate map pair')
        if include_gates is None:
            include_gates = all(gates)
        force = len(catalog) == 514
        for index, resource in _arenas(include_gates, force).items():
            require(catalog.get(index) == resource, f'Unexpected Survival arena index {index}')
            check_spawn(read(resource + '.map'), resource)
            # If gates are added in this build, the assembled pack verifies
            # their image and radar dependencies together with the other maps.
            if index < 509 and (index not in GATES or all(gates)):
                radar_hashes(layers[f'r_{resource}.spm'], resource)
        current = {name: read(name) for name in MEMBERS}
        return compile_tables(current, include_gates, force)
