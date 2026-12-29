"""Compile main sources and run the MOD CLI without loading tests or the desktop."""
from __future__ import annotations

import argparse
import os
from pathlib import Path
import shutil
import subprocess
import sys

if __package__:
    from .java_runtime import runtime_jars
else:
    from java_runtime import runtime_jars

ROOT = Path(__file__).resolve().parents[2]
MAIN = "com.giga.nexas.transfer.pipeline.ModPipeline"


def checked(root: Path, relative: str) -> Path:
    path = root / relative
    if not path.is_relative_to(root) or path.resolve() != path:
        raise ValueError(f"Expected a real path under the checkout: {path}")
    for parent in (path, *path.parents):
        if parent == root:
            break
        if parent.is_symlink() or getattr(parent, "is_junction", lambda: False)():
            raise ValueError(f"Unexpected redirected build path: {parent}")
    return path


def executable(name: str) -> str:
    location = shutil.which(name)
    if not location:
        raise FileNotFoundError(name)
    return location


def run(command: str, value: str, *, rebuild: bool, offline: bool) -> None:
    repo = checked(ROOT, ".mvn/repository")
    classes = checked(ROOT, "target/classes")
    temp = checked(ROOT, "target/bhe-tmp")
    for folder in (repo, temp):
        folder.mkdir(parents=True, exist_ok=True)
    env = dict(os.environ, TEMP=str(temp), TMP=str(temp), TMPDIR=str(temp), PYTHONDONTWRITEBYTECODE="1")
    options = [
        "-XX:-UsePerfData", f"-Djava.io.tmpdir={temp}", f"-Duser.home={temp}", "-Dfile.encoding=UTF-8",
        "-Dsun.stdout.encoding=UTF-8", "-Dsun.stderr.encoding=UTF-8",
        "-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8",
    ]
    env["MAVEN_OPTS"] = " ".join((env.get("MAVEN_OPTS", ""), *(f'"{opt}"' for opt in options))).strip()
    maven = executable("mvn.cmd" if os.name == "nt" else "mvn")
    subprocess.run([maven, "-q", "-ntp", *(["-o"] if offline else []),
                    f"-Dmaven.repo.local={repo}", "compile"], cwd=ROOT, env=env, check=True)

    # The same runtime-only JARs are used in the distributed desktop. The MOD
    # additionally reads local game inputs directly from the repository.
    classpath = os.pathsep.join(map(str, (classes, *runtime_jars(ROOT, repo))))
    if rebuild:
        options.append("-Dmod.rebuildAssets=true")
    java = "java.exe" if os.name == "nt" else "java"
    home = os.environ.get("JAVA_HOME")
    binary = str(Path(home) / "bin" / java) if home else executable(java)
    subprocess.run([binary, "-Xmx6g", *options, "-cp", classpath, MAIN, command, value],
                   cwd=ROOT, env=env, check=True)


def main(argv=None):
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("command", choices=["assemble", "validate-actor"])
    cli.add_argument("value", help="First pipeline stage, or local actor code")
    cli.add_argument("--rebuild-assets", action="store_true")
    cli.add_argument("--offline", action="store_true")
    args = cli.parse_args(argv)
    try:
        run(args.command, args.value, rebuild=args.rebuild_assets, offline=args.offline)
    except subprocess.CalledProcessError as error:
        print(f"{Path(error.cmd[0]).name} exited with {error.returncode}", file=sys.stderr)
        return error.returncode
    return 0


if __name__ == "__main__":
    sys.exit(main())
