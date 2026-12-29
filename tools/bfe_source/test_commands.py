"""Only locate commands and check cache inputs. Never execute a media publish action."""
from importlib.util import find_spec
from pathlib import Path
import unittest

from neko_bundle import conversion_sources
from run import GROUPS, resolve


class SourceCommandsTest(unittest.TestCase):
    def test_commands_are_explicit_and_resolve_inside_the_source_tree(self):
        tree = Path(__file__).resolve().parent
        for group, actions in GROUPS.items():
            for action in actions:
                module = find_spec(resolve(group, action))
                self.assertIsNotNone(module, action)
                self.assertTrue(Path(module.origin).resolve().is_relative_to(tree))
        for group, action in (("bad", "voices"), ("trio", "../prepare"), ("dialogue", "actions")):
            with self.assertRaises(ValueError):
                resolve(group, action)

    def test_bonus_cache_covers_production_sources_but_no_tests(self):
        tree = Path(__file__).resolve().parent
        paths = list(conversion_sources(tree))
        self.assertEqual(len(paths), len(set(paths)))
        self.assertTrue(all(f.is_file() for f in paths))
        self.assertFalse(any(f.name.startswith(("verify_", "test_")) for f in paths))
        for module in ("pilots/neko/roles.py", "pilots/neko/sprites.py", "pilots/trio/tuning.py",
                       "pilots/trio/codecs.py", "pilots/trio/actions.py", "pilots/trio/media.py",
                       "prepare_art.py", "upscale_meka.py", "neko_bundle.py"):
            self.assertIn(tree / module, paths)
