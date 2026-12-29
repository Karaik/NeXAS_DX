"""Check the five BFE encounters against the local PS2 disc without extracting any files.

The table contains the enemy types and counts. The deployment switch in
SLPM_659.04 supplies the order and life adjustments. Its shared tails are
followed explicitly. Coordinates for opponents come from the map's point pool.
"""
import argparse
import json
from pathlib import Path
import struct
import sys

SOURCE = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(SOURCE))
from prepare import DISC, Disc, cstring, require
from ps2_hell.arenas import ARENAS, _hell_rows, _reader, terrain

BIAS = 0xff000
DISPATCH = 0x3b7368
QUEUE = 0x19bf48
ORDER = (13, 17, 29, 30, 35)


def word(code, address):
    return struct.unpack_from('<I', code, address - BIAS)[0]


def spawn_calls(code, number):
    """Read only the small straight-line branches used by these five encounters."""
    require(number in ORDER, 'Not one of the selected Hell encounters')
    pc = word(code, DISPATCH + 4 * (number - 1))
    args = {}
    calls = []

    def literal(op):
        register = (op >> 16) & 31
        if op >> 21 == 0x120 and 4 <= register <= 10:  # addiu a0..t2, zero, signed immediate
            args[register] = (op & 0x7fff) - (op & 0x8000)
        elif op == 0x0000382d:  # move a3, zero (Tooru)
            args[7] = 0
        else:
            require(op >> 26 == 55 and (op >> 21) & 31 == 29, 'Unexpected PS2 spawn operand')

    for _ in range(80):
        require(0x1a5320 <= pc < 0x1a5f98, 'Unexpected PS2 dispatch location')
        op = word(code, pc)
        if op >> 16 == 0x1000:  # shared tail with a literal in the delay slot
            literal(word(code, pc + 4))
            pc += 4 + 4 * ((op & 0x7fff) - (op & 0x8000))
        elif op >> 26 in (2, 3):
            require((op & 0x3ffffff) * 4 == QUEUE, 'Unexpected PS2 deployment target')
            if op >> 26 == 3:
                literal(word(code, pc+4))
            require(set(args) == set(range(4, 11)), 'Missing PS2 deployment operand')
            values = [args[i] for i in range(4, 11)]
            require(values[:3] == [10, 10, 1] and values[4:6] == [300, 3], 'Unexpected CPU deployment')
            calls.append((values[3], values[6]))
            args.clear()
            if op >> 26 == 2:
                return calls
            pc += 8
        else:
            literal(op)
            pc += 4
    raise ValueError('Unterminated PS2 encounter')


def inspect(image):
    read = _reader(image)
    rows = _hell_rows(image, read)
    exe = image.read(image.files['SLPM_659.04'])
    names = 0x23625c - 73 * 0x214
    # Hell loads the fourth point block and subtracts 15 from the player's
    # horizontal coordinate. The third block is shuffled for the opponents.
    require([word(exe, pc) for pc in (0x1a526c, 0x1a5274, 0x1a527c)] ==
            [0x8de91464, 0x8dea1468, 0x2529fff1], 'Unexpected initial player position code')
    require([word(exe, pc) for pc in (0x1d65c4, 0x1d65c8)] ==
            [0x8c4a13e8, 0x8c4913e4], 'Unexpected actor point pool')
    cpus, output = {}, []
    for number in ORDER:
        row = rows[number-1]
        field = terrain(read(row['map'] + '.MAP'))
        player = row['player']
        require(field.open_at(*player), 'Player outside original field')
        entries = spawn_calls(exe, number)
        require([i for i, _ in entries] == [e['id'] for e in row['enemies'] for _ in range(e['count'])],
                'Hell row and deployment switch disagree')
        enemies = []
        for unit, change in entries:
            index = names + unit * 0x214
            title = cstring(exe[index:index+260])
            stem = cstring(exe[index+260:index+520]).upper()
            cpu = read(stem+'.CPU')
            cpus[unit] = cpu
            # 1BF62C loads the two CPU header words. 1D65D8 either overrides
            # the additional gauge count or adjusts it by change + 1.
            base, extra = struct.unpack_from('<hh', cpu)
            count = 2 if unit == 0 else min(7, max(0, base + extra))
            count = change if change >= 0 else max(0, count + 1 + change)
            enemies.append(dict(unit=unit, name=title, cpu=stem, bars=count + 1))
        output.append(dict(stage=number, map=509 + ARENAS.index((number, row['map'])), music=row['dxBgm'],
                           player=player, points=field.points, enemies=enemies))
    return cpus, output


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--cpu-pipe', action='store_true', help='Pipe original CPU members to the Java DTO check')
    options = parser.parse_args()
    if options.cpu_pipe and not DISC.is_dir():
        # Empty stream means the optional local medium is absent. A damaged
        # input must fail loudly instead of silently disabling verification.
        return
    with Disc(DISC) as image:
        cpus, rows = inspect(image)
    if options.cpu_pipe:
        require(not sys.stdout.isatty(), 'The CPU frame stream requires a pipe')
        for unit, payload in sorted(cpus.items()):
            sys.stdout.buffer.write(struct.pack('>II', unit, len(payload)))
            sys.stdout.buffer.write(payload)
    else:
        print(json.dumps(rows, ensure_ascii=False, indent=2))


if __name__ == '__main__':
    main()
