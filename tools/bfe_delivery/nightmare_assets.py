"""Build the local Hell soundtrack and ordinary Survival tables under the managed Neko run."""
import argparse
from pathlib import Path
import struct
import sys

from nightmare_survival import MEMBERS, compile_tables
from pac import require
from prepare_named import checked
from publish import ROOT

# The combat scripts use these BHE BGMPlay indices. Append the two phase
# changes for the three Misakis last to keep the opening tracks stable. Never infer
# music from Hell.dat column 4 (an illustration), or replace an existing DX song.
TRACKS = (0, 1, 4, 5, 6, 7, 8, 9, 10, 11, 14, 15, 17, 22, 25, 27, 28, 29, 30, 36, 38, 20, 18)
DX_COUNT = 92
MUSIC = {source: DX_COUNT + i for i, source in enumerate(TRACKS)}
STOCK = ROOT / 'src/main/resources/game/bsdx/dat'
BHE = ROOT / 'src/main/resources/game/bhe/dat'
HEADER = struct.pack('<5i', 4, 1, 1, 2, 2)


def music_rows(data):
    require(data.startswith(HEADER), 'Unexpected BGM table schema')
    pos = len(HEADER)
    while pos < len(data):
        cut = data.index(0, pos)
        end = data.index(0, cut + 1)
        file = data[pos:cut].decode('cp932')
        title = data[cut + 1:end].decode('cp932')
        loop, volume = struct.unpack_from('<ii', data, end + 1)
        require(file and Path(file).name == file and file not in ('.', '..') and title
                and -1 <= loop and 0 <= volume <= 100, 'Malformed BGM row')
        yield file, title, loop, volume
        pos = end + 9


def soundtrack(media):
    media = Path(media).resolve(strict=True)
    dx = (STOCK / 'BGM.dat').read_bytes()
    bhe = (BHE / 'bgm.dat').read_bytes()
    require((media / 'bgm.dat').read_bytes() == bhe, 'The BHE soundtrack table differs from this build')
    rows = list(music_rows(bhe))
    require(len(rows) == 39 and len(list(music_rows(dx))) == DX_COUNT, 'Incorrect source game BGM count')
    result = {}
    table = bytearray(dx)
    for index in TRACKS:
        filename, title, loop, volume = rows[index]
        # Only use the selected user's local media library, never network music.
        source = (media / (filename + '.ogg')).resolve(strict=True)
        require(source.parent == media and source.is_file(), 'Invalid soundtrack input')
        data = source.read_bytes()
        require(data.startswith(b'OggS') and data[28:35] == b'\x01vorbis', f'Expected Vorbis for BHE track {index}')
        last = data.rfind(b'OggS')
        require(last >= 35 and last + 27 <= len(data) and data[last + 5] & 4
                and struct.unpack_from('<Q', data, last + 6)[0] > loop,
                f'Invalid final page or loop point in BHE track {index}')
        require(loop >= 0, 'Non-looping BHE track selected for combat')
        code = f'NXBHE{index:02d}'
        result[code + '.ogg'] = data
        table.extend((code + '\0' + title + '\0').encode('cp932'))
        table.extend(struct.pack('<ii', loop, volume))
    result['BGM.dat'] = bytes(table)
    return result


def build(media, out):
    out = checked(out)
    require(not out.exists() and out.is_relative_to(ROOT / 'target/bfe-neko-builds'),
            'Choose a new assets directory in a managed Neko run')
    from nightmare_survival import check_spawn
    sys.path.insert(0, str(ROOT / 'tools/bfe_source'))
    from prepare import DISC
    from bfe_hell_map import collect, BGM_ROWS, MAPS
    assets = soundtrack(media)
    ps2 = collect(DISC)
    for name in MAPS:
        check_spawn(ps2[name + '.map'], name)
    require(not ps2.keys() & assets.keys(), 'BFE arena or music name collision')
    assets.update(ps2)
    for name, title, first, volume in BGM_ROWS:
        require(name + '.ogg' in ps2, 'Missing BFE music source')
        assets['BGM.dat'] += (name + '\0' + title + '\0').encode('cp932') + struct.pack('<ii', first, volume)
    require(len(list(music_rows(assets['BGM.dat']))) == 125, 'Unexpected soundtrack size')
    assets.update(compile_tables({file: (STOCK / file).read_bytes() for file in MEMBERS}, True, True))
    out.mkdir()
    for name, blob in assets.items():
        with (out / name).open('xb') as f:
            f.write(blob)
        require((out / name).read_bytes() == blob, 'Output changed: ' + name)
    print(f'Prepared {len(TRACKS)} BHE tracks, {len(MAPS)} PS2 arenas, {len(BGM_ROWS)} PS2 tracks '
          f'and {len(MEMBERS)} Survival tables')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--resources', type=Path, required=True)
    parser.add_argument('--out', type=Path, required=True)
    args = parser.parse_args()
    build(args.resources, args.out)
