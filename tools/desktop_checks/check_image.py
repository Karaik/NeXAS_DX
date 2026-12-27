"""Run packaged Windows UI verification without changing the foreground desktop or registry preferences."""
from __future__ import annotations

import argparse
import os
import subprocess
import sys
from pathlib import Path

from measure import ROOT

HERE = Path(__file__).resolve().parent
PROBE = "com.giga.nexas.stage.studio."


def check(args):
    base = ROOT / "target"
    dest = args.out.absolute()
    app = args.app.resolve()
    game = args.game.resolve()
    config = args.config.resolve()
    if (dest.resolve() != dest or dest.exists() or base != base.resolve()
            or any(not item.is_relative_to(base) for item in (dest, app, game, config))):
        raise ValueError("Use a local build, game, test settings and a fresh result directory under target/")
    if not (game / "05ModBfe.pac").is_file() or not config.is_file():
        raise FileNotFoundError("Prepare a matching local game and an independent 127-unit Config.dat")
    classes = dest / "classes"
    fixture = dest / "Editor"
    classes.mkdir(parents=True)
    env = dict(os.environ)
    env["TMPDIR"] = env["TEMP"] = env["TMP"] = str(dest)
    env["JAVA_TOOL_OPTIONS"] = f'-XX:-UsePerfData -Dfile.encoding=UTF-8 "-Duser.home={dest}" "-Djava.io.tmpdir={dest}"'

    def run(*cmd):
        subprocess.run(cmd, cwd=ROOT, env=env, check=True)

    def invoke(tool, *params):
        run(sys.executable, "-B", HERE / tool, *params)

    libraries = str(app / "app" / "*")
    run("javac", "-proc:none", "-encoding", "UTF-8", "-cp", libraries, "-d", classes,
        *sorted(HERE.glob("*.java")), ROOT / "src/test/java/com/giga/nexas/IsolatedPreferences.java")
    runtime = app / "runtime/bin/java.exe"
    jvm = (runtime, "--add-modules", "javafx.controls,javafx.fxml", "-Xmx1g", "-Dprism.order=sw",
           "-Dnexas.privateDesktop=true", "-Djava.util.prefs.PreferencesFactory=com.giga.nexas.IsolatedPreferences",
           "-cp", str(classes) + os.pathsep + libraries)
    run(*jvm, PROBE + "EditorProbe", "prepare", fixture, game)

    invoke("launchers.py", "--app", app, "--out", dest / "launchers", "--classes", classes, "--game", game)
    for name, inputs, marker in [
        ("StudioWorkflow", (game, config), "WORKFLOW_OK"),
        ("ConverterWorkflow", (fixture,), "CONVERTER_OK"),
        ("CompactLayout", (fixture,), "LAYOUT_OK"),
    ]:
        log = dest / (name + ".log")
        invoke("private_run.py", "--log", log, "--", *jvm, PROBE + name, dest / name, *inputs)
        output = log.read_text(encoding="utf-8", errors="replace")
        if marker not in output or "WARNING" in output or "Exception" in output:
            raise RuntimeError(f"Check {log}")
        print(output.strip().splitlines()[-1], flush=True)

    if args.measure:
        # Keep the pre-rating sample off the production classpath. Only the performance
        # JVM uses this fixed workload, and the guide images always show the release project.
        frozen = classes / "stage" / "overdrive.json"
        frozen.parent.mkdir()
        original = subprocess.check_output(["git", "show", "4a4bc950d:src/main/resources/stage/overdrive.json"], cwd=ROOT)
        frozen.write_bytes(original.replace(b"\r\n", b"\n").replace(b"\n", b"\r\n"))
        for label, image in (("after", app), ("before", args.before)):
            if not image:
                continue
            for test, options in (("ui", []), ("editor", ["--editor", fixture])):
                invoke("measure.py", "--app", image.resolve(), "--out", dest / (label + "-" + test),
                       "--game", game, "--classes", classes, "--count", "7", *options)


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--app", type=Path, required=True)
    cli.add_argument("--out", type=Path, required=True)
    cli.add_argument("--game", type=Path, default=ROOT / "target/bhe-user-playable/game")
    cli.add_argument("--config", type=Path, default=ROOT / "target/NeXAS-Recommended-SET20/Config.dat")
    cli.add_argument("--measure", action="store_true")
    cli.add_argument("--before", type=Path, help="Local pre-change package to compare when using --measure")
    check(cli.parse_args())
