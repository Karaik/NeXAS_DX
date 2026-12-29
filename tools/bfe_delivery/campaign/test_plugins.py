"""Only isolated menu records and an in-memory copy of the executable are mutated."""
from contextlib import ExitStack
import json
from pathlib import Path
import struct
import unittest

from campaign.plugins import verify_camera_runtime, verify_plugins
from pac import Archive

ROOT = Path(__file__).resolve().parents[3]
STOCK = ROOT / "src/main/resources/game/bsdx/dat"
TARGET = ROOT / "target"
BUILD = TARGET / "bfe-neko-builds/latest.json"


class Program:
    def __init__(self, data):
        self.data = data

    def read_bytes(self):
        return self.data


@unittest.skipUnless(BUILD.is_file(), "Build the Neko layer first")
class PluginTreeTest(unittest.TestCase):
    def setUp(self):
        receipt = json.loads(BUILD.read_bytes())
        self.program = Path(receipt["exe"])
        self.stack = self.enterContext(ExitStack())
        self.archive = Archive(Path(receipt["pac"]), self.stack)

    def test_child_titles_cannot_be_flat_or_swapped(self):
        read = self.archive.read
        self.assertTrue(verify_plugins(read, STOCK))
        order = read("pluginlist.dat")
        source = list(struct.unpack_from("<311I", order, 8))
        for first, second in [(307, 309), (24, 308), (306, 314), (312, 313)]:
            indices = source.copy()
            a, b = indices.index(first), indices.index(second)
            indices[a], indices[b] = indices[b], indices[a]
            modified = order[:8] + struct.pack("<311I", *indices)
            with self.assertRaises(ValueError):
                verify_plugins(lambda name: modified if name == "pluginlist.dat" else read(name), STOCK)
        key = "【耐久力ブロック】【追加耐久ゲージ１】.png"
        with self.assertRaises(ValueError):
            verify_plugins(lambda name: read("【自機の早期退場】.png") if name == key else read(name), STOCK)

    def test_mixed_versions_and_partial_camera_corrections_are_rejected(self):
        verify_camera_runtime(self.program, True)
        with self.assertRaises(ValueError):
            verify_camera_runtime(self.program, False)
        data = bytearray(self.program.read_bytes())
        for va in (0x45cb4e, 0x446638, 0x446652):
            modified = data.copy()
            modified[va - 0x400c00 + 1] ^= 4
            with self.assertRaises(ValueError):
                verify_camera_runtime(Program(modified), True)
