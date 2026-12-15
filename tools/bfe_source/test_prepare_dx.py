import tempfile
import unittest
from pathlib import Path

import prepare_dx as dx


class PrepareDxTest(unittest.TestCase):
    def test_extract_reuse_conflicts_and_missing_members(self):
        scratch = dx.ROOT / "target/bfe-tmp/source"
        scratch.mkdir(parents=True, exist_ok=True)
        with tempfile.TemporaryDirectory(dir=scratch) as name:
            dest = Path(name) / "dx"
            self.assertEqual(182, dx.prepare(dx.PAC, dest))
            self.assertEqual(182, len(list(dest.iterdir())))
            self.assertEqual(0, dx.prepare(None, dest))
            first = dest / "Tooru.mek"
            retained_time = first.stat().st_mtime_ns
            removed = dest / "Tooru.waz"
            removed.unlink()
            self.assertEqual(1, dx.prepare(dx.PAC, dest))
            self.assertEqual(retained_time, first.stat().st_mtime_ns)
            extra = dest / "unrelated.bin"
            extra.write_bytes(b"untouched")
            with self.assertRaises(ValueError):
                dx.prepare(dx.PAC, dest)
            self.assertEqual(b"untouched", extra.read_bytes())
            extra.unlink()
            removed.unlink()
            first.write_bytes(b"conflict")
            with self.assertRaises(FileExistsError):
                dx.prepare(dx.PAC, dest)
            self.assertFalse(removed.exists())
            self.assertEqual(b"conflict", first.read_bytes())


if __name__ == "__main__":
    unittest.main()
