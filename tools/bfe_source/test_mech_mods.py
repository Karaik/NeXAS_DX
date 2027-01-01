"""Local-only tests for the pinned kit, the combat cache and v3 table comparison."""
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

from johalon import pinned
import mech_mods as bundle
from verify_mech_mods import compare


class MechModInputsTest(unittest.TestCase):
    def test_only_reviewed_source_files_are_copied(self):
        self.assertEqual(len(set(pinned.FILES)), len(pinned.FILES))
        for name in pinned.FILES:
            self.assertTrue(name == "LICENSE" or Path(name).suffix in {".json", ".java", ".py"})
            self.assertFalse(Path(name).is_absolute())
            self.assertNotIn("..", Path(name).parts)
        with tempfile.TemporaryDirectory(dir=bundle.TARGET) as tmp:
            root = Path(tmp)
            data = {n: b"first\nsecond\n" for n in pinned.FILES}
            checksum = pinned.signature(data)
            self.assertEqual(checksum, pinned.signature({n: b"first\r\nsecond\r\n" for n in data}))
            with patch.object(pinned, "CODE_SHA", checksum):
                pinned.write_sources(root, data)
                self.assertEqual(data, pinned.sources(root))
                changed = root / "tools/mech_build.py"
                changed.write_bytes(b"edited")
                with self.assertRaises(ValueError):
                    pinned.write_sources(root, data)
                self.assertEqual(changed.read_bytes(), b"edited")
                with self.assertRaises(ValueError):
                    pinned.sources(root)

    def test_unrecognized_generated_inputs_are_kept(self):
        with tempfile.TemporaryDirectory(dir=bundle.TARGET) as tmp:
            file = Path(tmp) / "Genha.waz"
            file.write_bytes(b"manual edit")
            with self.assertRaises(ValueError):
                bundle.inventory(file.parent)
            self.assertEqual(b"manual edit", file.read_bytes())

    def test_comparison_uses_names_without_losing_index_or_multiple_hit_order(self):
        fields = ["No", "Name", "Hits"]
        expected = [["0", "A", "1\n2"], ["1", "B", "3"], ["2", "A", "4"]]
        actual = [["0", "B", "3"], ["1", "A", "1<br>2"], ["2", "A", "4"]]
        with patch("verify_mech_mods.reference", return_value=(fields, expected)):
            self.assertEqual(3, compare("X", fields, actual))
            for bad in (["0", "B", "9"], ["0", "C", "3"], ["1", "B", "3"]):
                with self.assertRaises(ValueError):
                    compare("X", fields, [bad, *actual[1:]])
            with self.assertRaises(ValueError):
                compare("X", fields, [actual[0], ["1", "A", "2<br>1"], actual[2]])

    @unittest.skipUnless(bundle.CACHE.is_dir(), "Prepare v3 inputs first")
    def test_materialized_combat_set_has_no_menu_dll_or_audio(self):
        files = bundle.inventory(bundle.CACHE)
        self.assertEqual(159, len(files))
        self.assertEqual({"tooru.mek", "genha.mek", "leviathan.mek"},
                         {name for name in files if name.endswith(".mek")})
        self.assertFalse(any(name.startswith(("select", "yuki")) for name in files))


if __name__ == "__main__":
    unittest.main()
