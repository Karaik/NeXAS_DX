"""Build the Windows desktop image from committed source, without bundling the checkout."""
from __future__ import annotations

import argparse
import hashlib
import io
import json
import os
import shutil
import stat
import subprocess
import xml.etree.ElementTree as ET
import zipfile
from pathlib import Path, PurePosixPath

ROOT = Path(__file__).resolve().parents[2]
# Explicit allowlist. A development repository also contains game resources, local saves and tests.
INPUTS = (
    "pom.xml", "LICENSE", "tools/New-DesktopImage.ps1", "src/main/java",
    "src/main/resources/icon.ico", "src/main/resources/exe", "src/main/resources/fxml",
    "src/main/resources/images", "src/main/resources/stage", "src/main/resources/research/bin立即数.csv",
)
NATIVE = {"exe/NexasPack.exe", "exe/libzstd.dll", "exe/zlib.dll", "exe/hell_runtime.hex", "exe/selector.hex"}


def digest(path: Path) -> str:
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def executable(name: str) -> str:
    path = shutil.which(name)
    if not path:
        raise FileNotFoundError(name)
    return path


def extract(destination: Path, commit: str) -> None:
    data = subprocess.check_output(["git", "archive", "--format=zip", commit, "--", *INPUTS], cwd=ROOT)
    with zipfile.ZipFile(io.BytesIO(data)) as archive:
        for item in archive.infolist():
            name = PurePosixPath(item.filename)
            if name.is_absolute() or ".." in name.parts or "\\" in item.filename or ":" in item.filename:
                raise ValueError(f"Unexpected source path {item.filename}")
            if stat.S_ISLNK(item.external_attr >> 16):
                raise ValueError(f"Linked release input {item.filename}")
            if item.is_dir():
                continue
            if item.filename.startswith("src/main/resources/exe/") and name.relative_to("src/main/resources").as_posix() not in NATIVE:
                raise ValueError(f"Review native resource {item.filename}")
            target = destination.joinpath(*name.parts)
            target.parent.mkdir(parents=True, exist_ok=True)
            with target.open("xb") as stream:
                stream.write(archive.read(item))


def runtime_jars(source: Path, repo: Path):
    # No test-scoped POI libraries, compiler plugins, or Lombok. JavaFX comes from the full JDK.
    settings = ET.parse(source / "pom.xml").find("{*}properties")
    groups = [
        ("cn.hutool", "hutool", ["hutool-core", "hutool-json"]),
        ("org.slf4j", "slf4j", ["slf4j-api"]),
        ("ch.qos.logback", "logback", ["logback-core", "logback-classic"]),
        ("com.fasterxml.jackson.core", "jackson", ["jackson-annotations", "jackson-core", "jackson-databind"]),
    ]
    for group, key, artifacts in groups:
        version = settings.findtext("{*}" + key + ".version")
        for artifact in artifacts:
            jar = repo / group.replace(".", "/") / artifact / version / f"{artifact}-{version}.jar"
            if not jar.is_file() or not jar.resolve().is_relative_to(repo):
                raise FileNotFoundError(jar)
            yield jar


def build(output: Path, offline: bool) -> None:
    target, repo = ROOT / "target", ROOT / ".mvn/repository"
    output = output.absolute()
    if (output != output.resolve() or target.resolve() != target or repo.resolve() != repo
            or not output.is_relative_to(target) or output == target or output.exists()):
        raise ValueError("Choose a fresh directory beneath target/")
    commit = subprocess.check_output(["git", "rev-parse", "--verify", "HEAD"], cwd=ROOT, text=True).strip()
    source = output / "src-snapshot"
    libs = output / "input"
    temp = output / "tmp"
    for folder in (source, libs, temp):
        folder.mkdir(parents=True)
    env = dict(os.environ)
    env["TMPDIR"] = env["TEMP"] = env["TMP"] = str(temp)
    env["JAVA_TOOL_OPTIONS"] = f'-XX:-UsePerfData -Dfile.encoding=UTF-8 "-Duser.home={temp}" "-Djava.io.tmpdir={temp}"'
    env["MAVEN_ARGS"] = "-ntp"

    def run(*command):
        subprocess.run(command, cwd=source, env=env, check=True)

    extract(source, commit)
    print("Source", commit, flush=True)
    run(executable("mvn.cmd"), "-q", *(["-o"] if offline else []), f"-Dmaven.repo.local={repo}", "compile")
    for jar in runtime_jars(source, repo):
        shutil.copyfile(jar, libs / jar.name)
    shutil.copyfile(source / "LICENSE", libs / "LICENSE")
    app = libs / "StageStudio.jar"
    run(executable("jar"), "--create", "--file", app, "--main-class", "com.giga.nexas.MainApplication",
        "-C", source / "target/classes", ".")
    with zipfile.ZipFile(app) as jar:
        files = set(jar.namelist())
        if not (NATIVE | {"fxml/MainView.fxml", "fxml/HellView.fxml", "stage/overdrive.json",
                          "stage/maps.tsv", "stage/bhe-mirrors.json", "stage/nightmare.json",
                          "stage/bfe/decisions.json", "stage/bfe/weapons.tsv",
                          "stage/nightmare-en.tsv", "stage/sou-weapon-usage.tsv", "stage/weapon-guide.tsv",
                          "research/bin立即数.csv"}).issubset(files):
            raise ValueError("Desktop image is missing required resources")
        for name in files:
            if name.lower().endswith((".pac", ".dat", ".bin", ".waz", ".mek", ".iso", ".ogg")):
                raise ValueError(f"Unexpected game data in application JAR: {name}")
    run(executable("pwsh"), "-NoLogo", "-NoProfile", "-NonInteractive", "-File", source / "tools/New-DesktopImage.ps1",
        "-InputDirectory", libs, "-MainJar", app.name, "-Destination", output)
    image = output / "NeXASConverter"
    icon = digest(source / "src/main/resources/icon.ico")
    for name in ("NeXASConverter", "NeXASStageStudio", "NeXASConverter-SFW", "NeXASStageStudio-SFW"):
        config = (image / "app" / f"{name}.cfg").read_text(encoding="utf-8")
        if not (image / f"{name}.exe").is_file() or digest(image / f"{name}.ico") != icon:
            raise ValueError(f"Missing launcher or wrong icon: {name}")
        if ("-Dnexas.sfw=true" in config) != name.endswith("-SFW"):
            raise ValueError(f"Unexpected SFW setting: {name}")
    receipt = {"source": commit, "version": ET.parse(source / "pom.xml").findtext("{*}version"),
               "icon": icon, "jars": {p.name: digest(p) for p in sorted(libs.glob("*.jar"))}}
    (output / "build.json").write_text(json.dumps(receipt, indent=2) + "\n", encoding="utf-8")
    print("Image", image, digest(app))


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--out", type=Path, required=True)
    cli.add_argument("--offline", action="store_true", help="Use the populated repository under .mvn")
    args = cli.parse_args()
    build(args.out, args.offline)
