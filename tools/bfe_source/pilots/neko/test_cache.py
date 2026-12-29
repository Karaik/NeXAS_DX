"""Small cache fixtures. No game files or installed conversion tools are changed."""
import json
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch

import neko_bundle as cache
from pilots.trio import codecs as bridge
from prepare import Member


class NekoCacheTest(unittest.TestCase):
    def setUp(self):
        tmp = TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = Path(tmp.name).resolve()
        self.target = self.root / "target"
        self.target.mkdir()

    def test_tooru_config_prefers_current_tree_and_fingerprints_only_the_selected_file(self):
        kit = self.root / "kit/tools"
        kit.mkdir(parents=True)
        old = kit.parent / "mods/phase3b_tooru/mech_config.py"
        new = kit.parent / "mods/mechs/tooru/mech_config.py"
        with patch.object(cache, "KIT", kit):
            with self.assertRaisesRegex(ValueError, "mechs.*tooru.*phase3b_tooru"):
                bridge.tooru_config(kit)
            old.parent.mkdir(parents=True)
            old.write_text("TEMPLATE = {2: 3}", encoding="utf-8")
            self.assertEqual(old, bridge.tooru_config(kit))
            self.assertEqual({2: 3}, bridge.tooru_templates(kit, [2]))
            previous = cache.source_digest([])
            new.parent.mkdir(parents=True)
            new.write_bytes(old.read_bytes())
            self.assertEqual(new, bridge.tooru_config(kit))
            current = cache.source_digest([])
            self.assertNotEqual(previous, current)
            old.write_text("TEMPLATE = {2: 8}", encoding="utf-8")
            self.assertEqual(current, cache.source_digest([]))
            new.write_text("TEMPLATE = {2: 4}", encoding="utf-8")
            self.assertNotEqual(current, cache.source_digest([]))
            self.assertEqual({2: 4}, bridge.tooru_templates(kit, [2]))

    def test_invalid_modern_config_does_not_silently_load_old_templates(self):
        kit = self.root / "tools"
        kit.mkdir()
        old = self.root / "mods/phase3b_tooru/mech_config.py"
        old.parent.mkdir(parents=True)
        old.write_text("TEMPLATE = {2: 3}", encoding="utf-8")
        new = self.root / "mods/mechs/tooru/mech_config.py"
        new.parent.mkdir(parents=True)
        for source in ("bad =", "OTHER = 3", "TEMPLATE = []", "TEMPLATE = {'2': 3}",
                       "TEMPLATE = {2: False}", "TEMPLATE = {2: -1}", "TEMPLATE = {2: 153}"):
            with self.subTest(source=source):
                new.write_text(source, encoding="utf-8")
                with self.assertRaisesRegex(ValueError, "mech_config.py"):
                    bridge.tooru_templates(kit, [2])
        new.unlink()
        new.mkdir()
        with self.assertRaisesRegex(ValueError, "mech_config.py"):
            bridge.tooru_config(kit)

    def test_codec_content_and_relative_names_but_not_ui_or_mtime(self):
        classes = self.target / "classes"
        parser = classes / "com/giga/nexas/dto/bsdx/waz/WazParser.class"
        parser.parent.mkdir(parents=True)
        parser.write_bytes(b"v1")
        ui = classes / "com/giga/nexas/stage/StudioView.class"
        ui.parent.mkdir()
        ui.write_bytes(b"v1")
        original = cache.codec_digest(classes, [])
        parser.touch()
        ui.write_bytes(b"v2")
        self.assertEqual(original, cache.codec_digest(classes, []))
        parser.write_bytes(b"v2")
        self.assertNotEqual(original, cache.codec_digest(classes, []))
        parser.write_bytes(b"v1")
        parser.rename(parser.with_name("WazGenerator.class"))
        self.assertNotEqual(original, cache.codec_digest(classes, []))
        jar = self.root / "library.jar"
        jar.write_bytes(b"dependency")
        self.assertNotEqual(cache.codec_digest(classes, [jar]), cache.codec_digest(classes, []))

    def test_disc_content_instead_of_filename_or_timestamp(self):
        path = self.root / "game.iso"
        path.write_bytes(b"0123456789")
        members = [Member("part", 0, 3, 5)]
        before = cache.bank_digest(path, members)
        path.write_bytes(b"X123456789")
        self.assertEqual(before, cache.bank_digest(path, members))
        path.write_bytes(b"X123X56789")
        self.assertNotEqual(before, cache.bank_digest(path, members))
        path.write_bytes(b"short")
        with self.assertRaises(ValueError):
            cache.bank_digest(path, members)

    def test_rebuild_ignores_only_valid_cache_and_preserves_altered_data(self):
        dest = self.target / "bfe-neko-input"
        dest.mkdir()
        for i in range(301):
            (dest / str(i)).write_bytes(b"input")
        old = {"schema": cache.FORMAT, "inputs": "test", "files": cache.inventory(dest)}
        (dest / cache.MANIFEST).write_text(json.dumps(old), encoding="utf-8")
        stamp = dict(schema=cache.FORMAT, inputs="test")
        with patch.object(cache, "ROOT", self.root), patch.object(cache, "inputs", return_value=stamp), \
                patch.object(cache, "convert", side_effect=RuntimeError("conversion stopped")) as convert:
            cache.prepare(None, None, None, None, dest)
            convert.assert_not_called()
            with self.assertRaisesRegex(RuntimeError, "conversion stopped"):
                cache.prepare(None, None, None, None, dest, rebuild=True)
            self.assertEqual(old["files"], cache.inventory(dest))
            (dest / "2").write_bytes(b"edited")
            with self.assertRaisesRegex(ValueError, "Preserving altered"):
                cache.prepare(None, None, None, None, dest, rebuild=True)
            self.assertEqual(1, convert.call_count)
            self.assertEqual(b"edited", (dest / "2").read_bytes())

    def test_concurrent_rebuild_cannot_remove_another_builds_lock(self):
        lock = self.target / ".neko-input.lock"
        lock.write_bytes(b"busy")
        with patch.object(cache, "ROOT", self.root):
            with self.assertRaises(FileExistsError):
                cache.prepare(None, None, None, None, self.target / "bfe-neko-input", rebuild=True)
        self.assertEqual(b"busy", lock.read_bytes())

    def test_failed_install_keeps_the_previous_generation(self):
        live = self.target / "bfe-neko-input"
        live.mkdir()
        (live / "valid").write_bytes(b"verified")
        with self.assertRaises(OSError):
            cache.promote(self.target / "no-stage", live)
        self.assertEqual(b"verified", (live / "valid").read_bytes())
        self.assertEqual([live], list(self.target.iterdir()))
