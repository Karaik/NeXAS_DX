"""One disposable, local 256-row menu fixture. No placeholder slots in a delivered package."""
from contextlib import ExitStack
from pathlib import Path
import argparse
import struct
import sys

sys.dont_write_bytecode = True
TOOLS = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(TOOLS))
sys.path.insert(0, str(TOOLS / 'bfe_delivery'))

from bhe_runtime_session import PROJECT_ROOT, check_no_links, file_record, write_json
from bhe_background_test.initializer import require
from bhe_init import overlay
from pac import Archive

ROOT = PROJECT_ROOT / 'target' / 'nightmare'
NAMES = {'sou.mek': (213, 213, 1), 'kou.mek': (155, 387, 3)}


def extend(blob, key):
    """Reuse the local first ordinary action, including all three preload rows for Kou."""
    expected, materials, levels = NAMES[key]
    offsets = struct.unpack_from('<6I', blob)
    start, end, pos = offsets[2], offsets[3], offsets[5]
    require(24 <= start < end <= pos < len(blob) and struct.unpack_from('<II', blob, start) == (expected, 1),
            'Wrong player table length')
    cursor = start + 8
    for _ in range(3):
        cursor = blob.index(0, cursor, end) + 1
    fields = blob[cursor:cursor + 19*4]
    values = struct.unpack('<19i', fields)
    require(values[7] == 0 and not (values[17] & 2) and values[18] == 1, 'Expected visible normal action')

    def number():
        nonlocal pos
        value = struct.unpack_from('<I', blob, pos)[0]
        pos += 4
        require(value <= (len(blob)-pos)//4, 'Invalid material count')
        return value

    def entry():
        nonlocal pos
        for _ in range(3):
            for _ in range(number()):
                size = number()
                pos += 4*size

    for _ in range(7):
        entry()
    for _ in range(number()):
        entry()
    tail = pos
    for i in range(materials):
        entry()
        if i+1 == levels:
            preload = blob[tail:pos]
    require(pos == len(blob), 'Incorrect preload boundary')
    extra = bytearray()
    for i in range(expected, 256):
        extra.extend(struct.pack('<I', 1))
        extra.extend(f"Test {i}\0NX_PROBE_{i}\0Disposable capacity probe\0".encode('ascii'))
        extra.extend(fields)
    result = bytearray(blob[:end]) + extra + blob[end:] + preload*(256-expected)
    struct.pack_into('<I', result, start, 256)
    for i in range(3, 6):
        struct.pack_into('<I', result, 4*i, offsets[i]+len(extra))
    return bytes(result)


def verify_fixture(patch):
    import json
    patch = check_no_links(patch)
    require(patch.parent.parent == ROOT and patch.parent.name.startswith('limit-')
            and patch.name == '05ModBfe.pac', 'Expected the isolated limit fixture')
    data = json.loads(check_no_links(patch.with_name('limit.json')).read_bytes())
    original = check_no_links(PROJECT_ROOT / data['source'])
    require(original.is_relative_to(PROJECT_ROOT / 'target') and original != patch and
            file_record(original) == data['before'] and file_record(patch) == data['after'], 'Fixture identity changed')
    with ExitStack() as stack:
        base, extended = Archive(original, stack), Archive(patch, stack)
        require(base.members.keys() == extended.members.keys(), 'Fixture member set changed')
        for key in NAMES:
            require(extended.read(key) == extend(base.read(key), key), f'Changed fixture tail in {key}')


def create(source, label):
    source = check_no_links(source)
    require(source.is_relative_to(PROJECT_ROOT / 'target') and source.name == '05ModBfe.pac'
            and label.isascii() and label.isalnum(), 'Expected a local candidate and short label')
    folder = check_no_links(ROOT / ('limit-' + label))
    folder.mkdir()
    with ExitStack() as stack:
        base = Archive(source, stack)
        replacements = {key: (base.members[key][0], extend(base.read(key), key)) for key in NAMES}
    patch = folder / '05ModBfe.pac'
    overlay(source, patch, replacements)
    write_json(folder / 'limit.json', dict(source=source.relative_to(PROJECT_ROOT).as_posix(),
                                          before=file_record(source), after=file_record(patch)))
    verify_fixture(patch)
    return patch


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--source', required=True, type=Path)
    parser.add_argument('--label', required=True)
    args = parser.parse_args()
    print(create(args.source, args.label))
