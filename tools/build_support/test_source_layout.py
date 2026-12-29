"""Keep the MOD build and editor model usable without JUnit or JavaFX.

These checks cover package declarations and explicit imports in the maintained
modules. They complement compilation and packaged UI tests, not runtime tracing.
"""
from graphlib import CycleError, TopologicalSorter
from pathlib import Path
import re
import unittest

JAVA = Path(__file__).resolve().parents[2] / "src/main/java"
ROOT = JAVA / "com/giga/nexas"
MODULES = ("stage", "transfer/bfe2bsdx", "transfer/bhe2bsdx/meka/sou", "transfer/pipeline")
PACKAGE = re.compile(r"^package\s+([\w.]+);", re.M)
IMPORT = re.compile(r"^import\s+(?:static\s+)?([\w.*]+);", re.M)


def sources():
    for folder in MODULES:
        for path in sorted((ROOT / folder).rglob("*.java")):
            source = path.read_text(encoding="utf-8-sig")
            yield path, PACKAGE.search(source), IMPORT.findall(source)


class SourceBoundariesTest(unittest.TestCase):
    def test_java_paths_follow_package_names(self):
        for folder in MODULES:
            self.assertTrue(any((ROOT / folder).rglob("*.java")), folder)
        for path, match, _ in sources():
            self.assertIsNotNone(match, path)
            self.assertEqual(path.parent, JAVA.joinpath(*match[1].split(".")), path)

    def test_build_and_stage_data_do_not_need_the_desktop_or_tests(self):
        ui = "com.giga.nexas.stage.studio"
        for path, match, imports in sources():
            for dependency in imports:
                self.assertFalse(dependency.startswith(("org.junit.", "org.mockito.")), (path, dependency))
                if not match[1].startswith(ui):
                    self.assertFalse(dependency.startswith(("javafx.", ui + ".")), (path, dependency))
                if match[1].startswith("com.giga.nexas.stage.project.edit"):
                    self.assertFalse(dependency.startswith(("com.giga.nexas.stage.game.",
                                                            "com.giga.nexas.stage.archive.")), (path, dependency))

    def test_imports_between_mod_packages_are_acyclic(self):
        units = list(sources())
        graph = {match[1]: set() for _, match, _ in units}
        for _, match, imports in units:
            owner = match[1]
            for dependency in imports:
                # Match the most specific package, including static imports and inner classes.
                prefix = dependency
                while prefix and prefix not in graph:
                    prefix = prefix.rpartition(".")[0]
                if prefix and prefix != owner:
                    graph[owner].add(prefix)
        try:
            tuple(TopologicalSorter(graph).static_order())
        except CycleError as error:
            self.fail("Package import cycle: " + " → ".join(error.args[1]))
