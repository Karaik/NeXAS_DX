"""The winning member in each bank must match the installed release byte for byte."""
import tempfile
import unittest
from pathlib import Path

import publish as base
from test_trio import archive
from verify_assembly import compare_layers


class AssemblyTest(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory(dir=base.TARGET)
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name)

    def pac(self, name, entries):
        path = self.root / name
        path.write_bytes(archive(entries))
        return path

    def test_compare_after_mounting_and_keep_aliases_distinct(self):
        first = self.pac('first.pac', {'Akao.waz': b'old', '赤緒.waz': b'new'})
        override = self.pac('last.pac', {'akao.waz': b'new'})
        complete = self.pac('combined.pac', {'Akao.waz': b'new', '赤緒.waz': b'new'})
        self.assertEqual(2, compare_layers([first, override], [complete]))
        with self.assertRaisesRegex(ValueError, 'akao.waz'):
            compare_layers([override, first], [complete])
        with self.assertRaisesRegex(ValueError, '赤緒.waz'):
            compare_layers([override], [complete])

    def test_added_member_or_one_changed_byte_fails(self):
        first = self.pac('first.pac', {'BatVoice.grp': b'voice'})
        changed = self.pac('changed.pac', {'BatVoice.grp': b'voicE'})
        extra = self.pac('extra.pac', {'extra.dat': b'extra'})
        with self.assertRaisesRegex(ValueError, 'batvoice.grp'):
            compare_layers([first], [changed])
        with self.assertRaisesRegex(ValueError, 'extra.dat'):
            compare_layers([first], [first, extra])
