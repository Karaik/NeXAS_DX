"""Launch contract. No Maven, game or external workspace is used in these tests."""
from pathlib import Path
import os
import subprocess
import unittest
from unittest.mock import patch

from . import launch_mod


class ModLauncherTest(unittest.TestCase):
    def setUp(self):
        self.commands = self.enterContext(patch.object(subprocess, "run"))
        self.enterContext(patch.object(launch_mod, "executable", side_effect=lambda name: name))
        self.enterContext(patch.object(launch_mod, "runtime_jars", return_value=[Path("runtime.jar")]))

    def test_build_uses_production_classpath_and_repository_temporary_directory(self):
        launch_mod.run("assemble", "Neko", rebuild=True, offline=True)
        self.assertEqual(self.commands.call_count, 2)
        compile_call, build_call = self.commands.call_args_list
        self.assertEqual("compile", compile_call.args[0][-1])
        self.assertIn("-o", compile_call.args[0])
        java = build_call.args[0]
        self.assertEqual([launch_mod.MAIN, "assemble", "Neko"], java[-3:])
        self.assertIn("-Dmod.rebuildAssets=true", java)
        classpath = java[java.index("-cp") + 1]
        self.assertEqual([str(launch_mod.ROOT / "target/classes"), "runtime.jar"], classpath.split(os.pathsep))
        for call in self.commands.call_args_list:
            self.assertEqual(launch_mod.ROOT, call.kwargs["cwd"])
            self.assertTrue(call.kwargs["check"])
            for key in ("TMP", "TEMP", "TMPDIR"):
                self.assertEqual(str(launch_mod.ROOT / "target/bhe-tmp"), call.kwargs["env"][key])

    def test_compile_failure_never_starts_assembly(self):
        self.commands.side_effect = subprocess.CalledProcessError(3, ["mvn"])
        with self.assertRaises(subprocess.CalledProcessError):
            launch_mod.run("assemble", "Jinki", rebuild=False, offline=False)
        self.assertEqual(1, self.commands.call_count)

    def test_single_actor_validation_uses_the_same_entry_point(self):
        launch_mod.run("validate-actor", "sou", rebuild=False, offline=False)
        java = self.commands.call_args.args[0]
        self.assertEqual([launch_mod.MAIN, "validate-actor", "sou"], java[-3:])
        self.assertNotIn("-Dmod.rebuildAssets=true", java)

    def test_redirected_paths_fail_before_the_first_command(self):
        with patch.object(Path, "resolve", return_value=launch_mod.ROOT.parent):
            with self.assertRaises(ValueError):
                launch_mod.run("assemble", "Neko", rebuild=False, offline=True)
        self.commands.assert_not_called()
