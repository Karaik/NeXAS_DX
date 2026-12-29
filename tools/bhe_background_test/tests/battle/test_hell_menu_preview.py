"""Exercise DiveX 1.08 Hell preview instructions offline, without opening a save.

python -B tools/bhe_background_test/test_hell_menu_preview.py -v
python -B tools/bhe_background_test/test_hell_menu_preview.py --exe <BaldrSky.exe> --pac <combined/05ModBfe.pac>

The explicit pair must contain the 256-stage campaign. The earlier installed
150-stage build and stock 100-stage tables can be checked independently.
"""
import argparse
from contextlib import ExitStack
from hashlib import sha256
from pathlib import Path
import struct
import sys
import unittest

try:
    import unicorn as uc
    from unicorn.x86_const import (UC_X86_REG_EAX as EAX, UC_X86_REG_EBX as EBX,
                                  UC_X86_REG_ECX as ECX, UC_X86_REG_ESI as ESI,
                                  UC_X86_REG_EDI as EDI, UC_X86_REG_EBP as EBP,
                                  UC_X86_REG_EIP as EIP, UC_X86_REG_ESP as ESP)
except ImportError:
    uc = None

ROOT = Path(__file__).resolve().parents[4]
sys.path.insert(0, str(ROOT / 'tools'))
from bfe_delivery.pac import Archive, require
sys.path.pop(0)

STOCK = ROOT / 'src/main/resources/game/bsdx'
ORIGINAL = ROOT / 'src/main/resources/bsdx_game/BaldrSky.exe'
INSTALLED = ROOT / 'target/bhe-user-playable/game'
EXE, PAC = INSTALLED / 'BaldrSky.exe', INSTALLED / '05ModBfe.pac'
CANDIDATE = False
ALIASES = {10: 9, 20: 19, 23: 22, 49: 48}
# Local 1.08 only: preload, checked vector, icon, focus, JP/EN label and string length.
RANGES = (
    (0x53d42b, 0x53d480), (0x437910, 0x43799d), (0x53aaf0, 0x53aba9),
    (0x541abc, 0x541ae5), (0x5401d1, 0x5401f2), (0x54022b, 0x540248),
    (0x44fda0, 0x44fdd1), (0x4af460, 0x4af491), (0x402210, 0x402228),
)
DIGEST = '70d8155ea029d7d711f990e728f2c6c7b149df2f1afb4da6ce52c62358de6348'
OWNER, ROWS, MEMBERS = 0x200000, 0x210000, 0x220000
MEKA, INFO, ICONS = 0x230000, 0x250000, 0x280000
MENU, BUTTON, STACK = 0x290000, 0x2a0000, 0x320000


def ids_and_counts(data):
    header = struct.pack('<24i', 23, 1, *([2] * 21), 1)
    require(data.startswith(header), 'Unexpected HellConfig.dat schema')
    start = len(header)
    while start < len(data):
        fields = data.index(0, start) + 1
        values = struct.unpack_from('<21i', data, fields)
        start = data.index(0, fields + 84) + 1
        yield values[2:10], values[10:18]


def meka_files(data):
    count, = struct.unpack_from('<I', data)
    require(count in (103, 127), 'Unexpected MekaGroup.grp count')
    pos = 4
    for _ in range(count):
        require(data[pos:pos + 4] == b'\x01\0\0\0', 'Disabled MekaGroup entry')
        end = data.index(0, pos + 4)
        name = data[pos + 4:end].decode('cp932')
        require(name and Path(name).name == name and ':' not in name, 'Invalid MEK filename')
        yield name + '.mek'
        pos = data.index(0, end + 1) + 1
    require(pos == len(data), 'Trailing MekaGroup data')


class Preview:
    """Replace the file loader only. Stop at the first successful string-size read."""

    def __init__(self, exe, read):
        image = exe.read_bytes()
        pieces = {lo: image[lo - 0x400c00:hi - 0x400c00] for lo, hi in RANGES}
        require(sha256(b''.join(pieces.values())).hexdigest() == DIGEST,
                f'Unknown DX menu instructions in {exe}')
        self.vm = vm = uc.Uc(uc.UC_ARCH_X86, uc.UC_MODE_32)
        # Keep low addresses unmapped to catch the original missing-info access.
        vm.mem_map(0x10000, 0xd00000)
        for pc, code in pieces.items():
            vm.mem_write(pc, code)
        files = list(meka_files(read('MekaGroup.grp')))
        self.put(0x86ce04, OWNER)
        self.put(OWNER + 4, OWNER + 0x100)
        self.put(OWNER + 0x100, OWNER + 4)
        self.put(OWNER + 16, MEMBERS, MEMBERS + len(files) * 4)
        for actor in range(len(files)):
            self.put(MEMBERS + 4 * actor, MEKA + 512 * actor)

        def table(name, width, address):
            data = read(name)
            header = struct.pack(f'<{width + 1}i', width, *([2] * width))
            body = data[len(header):]
            require(data.startswith(header) and len(body) == (len(files) - 4) * width * 4,
                    f'Unexpected {name} layout')
            vm.mem_write(address, body)
            return address + len(body)

        self.put(0xbe87d4, ROWS, table('Meka.dat', 2, ROWS))
        self.put(MENU + 0x180, ICONS, table('SelectMekaMenu.dat', 3, ICONS))

        def load_info(machine, pc, size, user):
            # 653360 loads five strings then 22 DWORDs. Only string lengths
            # and the group object's +68 pointer are used before our stop PC.
            address = machine.reg_read(ECX)
            actor = (address - MEKA) // 512
            data = read(files[actor])
            pos, stop = struct.unpack_from('<II', data)
            base = INFO + 256 * actor
            for index in range(5):
                end = data.index(0, pos)
                self.put(base + 28 * index + 20, end - pos)
                pos = end + 1
            require(pos + 88 == stop <= len(data), f'Invalid MEK header: {files[actor]}')
            self.put(address + 68, base)
            sp = machine.reg_read(ESP)
            machine.reg_write(ESP, sp + 4)
            machine.reg_write(EIP, self.get(sp))

        hook = vm.hook_add(uc.UC_HOOK_CODE, load_info, begin=0x653360, end=0x653360)
        for row in range(len(files) - 4):
            vm.reg_write(EBP, row)
            vm.reg_write(EBX, 0)
            self.run(0x53d42b, 0x53d480)
        vm.hook_del(hook)
        self.unloaded = {i for i in range(len(files)) if not self.get(MEKA + 512 * i + 68)}
        self.rows = list(ids_and_counts(read('HellConfig.dat')))

    def put(self, address, *values):
        self.vm.mem_write(address, struct.pack(f'<{len(values)}I', *values))

    def get(self, address):
        return struct.unpack('<I', self.vm.mem_read(address, 4))[0]

    def run(self, start, stop):
        self.vm.reg_write(ESP, STACK)
        self.vm.emu_start(start, stop, count=10000)
        require(self.vm.reg_read(EIP) == stop, f'Unexpected control flow at {self.vm.reg_read(EIP):x}')

    def remembered_row(self):
        # Synthetic last selection: eighth button on a page starting at 143.
        self.put(0xbe8628, MENU)
        self.put(MENU + 0x144, MENU + 0x200)
        self.put(BUTTON + 0x9c, 675)
        self.put(0x8774cc, 142)
        self.vm.reg_write(ESI, BUTTON)
        self.run(0x541abc, 0x53fbc0)
        return self.get(self.vm.reg_read(ESP) + 4)

    def icon(self, actor):
        self.vm.reg_write(ECX, MENU)
        self.put(STACK, 0x180000, actor)
        self.run(0x53aaf0, 0x180000)
        return self.vm.reg_read(EAX)

    def label(self, actor, english=False):
        self.put(STACK + 0x1c, actor)
        self.vm.reg_write(EDI, actor)
        self.run(0x54022b if english else 0x5401d1, 0x402228)


@unittest.skipUnless(uc, 'Needs Unicorn 2.x')
class HellMenuPreviewTest(unittest.TestCase):
    def check_hidden(self, menu, actor):
        self.assertEqual(menu.icon(actor), 0xffffffff)
        with self.assertRaises(uc.UcError) as fault:
            menu.label(actor)
        self.assertEqual(fault.exception.errno, uc.UC_ERR_READ_UNMAPPED)
        self.assertEqual(menu.vm.reg_read(EIP), 0x40221e)
        self.assertEqual(menu.vm.reg_read(EBX) + 0x14, 0x4c)

    def check_rows(self, menu):
        self.assertEqual(menu.unloaded, set(ALIASES))
        seen = set()
        for stage, (slots, _) in enumerate(menu.rows, 1):
            for value in slots:
                if value == -999 or abs(value) in seen:
                    continue
                actor = abs(value)
                with self.subTest(stage=stage, actor=actor):
                    self.assertNotEqual(menu.icon(actor), 0xffffffff)
                    menu.label(actor)
                    menu.label(actor, english=True)
                    seen.add(actor)

    @unittest.skipUnless(ORIGINAL.is_file() and (STOCK / 'dat/Meka.dat').is_file(), 'No local stock game')
    def test_original_and_four_variant_labels(self):
        menu = Preview(ORIGINAL, lambda name: (STOCK / Path(name).suffix[1:] / name).read_bytes())
        self.assertEqual(len(menu.rows), 100)
        self.check_rows(menu)
        for hidden, visible in ALIASES.items():
            with self.subTest(hidden=hidden):
                self.check_hidden(menu, hidden)
                self.assertNotEqual(menu.icon(visible), 0xffffffff)
                menu.label(visible)
                menu.label(visible, english=True)

    def test_saved_focus_and_campaign(self):
        if not CANDIDATE and not (EXE.is_file() and PAC.is_file()):
            self.skipTest('No installed game or explicit --exe and --pac pair')
        with ExitStack() as stack:
            archive = Archive(PAC, stack)
            menu = Preview(EXE, lambda name: archive.read(name.casefold()))
        self.assertIn(len(menu.rows), (256,) if CANDIDATE else (150, 256))
        row = menu.remembered_row()
        self.assertEqual(row, 149)
        # Former #150, fifth slot. Reproduce the exact C++ string dereference,
        # not just the missing icon. No player configuration is read or written.
        broken = (8, 9, 13, 112, 10, 121, -999, -999)
        for actor in broken[:4]:
            menu.label(actor)
        self.check_hidden(menu, broken[4])
        self.check_rows(menu)
        if len(menu.rows) == 256:
            # Sora and Sora2 share a single visible line. Keep both opponents.
            self.assertEqual(menu.rows[row], ((8, 9, 13, 112, 121, -999, -999, -999),
                                              (1, 2, 1, 1, 1, 0, 0, 0)))


if __name__ == '__main__':
    parser = argparse.ArgumentParser(add_help=False)
    parser.add_argument('--exe', type=Path)
    parser.add_argument('--pac', type=Path)
    args, rest = parser.parse_known_args()
    if args.exe or args.pac:
        if not (args.exe and args.pac):
            parser.error('Supply --exe and --pac together')
        if not uc:
            parser.error('Explicit candidate checks require Unicorn 2.x')
        EXE, PAC, CANDIDATE = args.exe, args.pac, True
    unittest.main(argv=[sys.argv[0], *rest])
