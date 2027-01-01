"""Invoke the pinned converter with this checkout's DX codecs and the user's PS2 asset layout."""
from pathlib import Path
import json
import os
import subprocess

from prepare import MEDIA, ROOT, require
from pilots.trio.codecs import codec_libraries

DX = ROOT / "src/main/resources/game/bsdx"


def stock(name):
    path = DX / name.split(".")[-1].lower() / name
    require(path.is_file() and path.resolve().is_relative_to(DX), f"Missing DX source {name}")
    return path.as_posix()


class Bridge:
    """PortTool checks parse → generate → parse on every output. Batch jobs below Windows' command limit."""

    def __init__(self, kit):
        self.home = kit
        self.vanilla = kit / "work/nexas_rt/json"
        self.classes = kit / "bridge"
        self.cp = os.pathsep.join(map(str, (self.classes, ROOT / "target/classes", *codec_libraries())))
        self.temp = "-Djava.io.tmpdir=" + str(self.classes)

    def compile(self):
        self.classes.mkdir()
        subprocess.run(["javac", "-J" + self.temp, "-encoding", "UTF-8", "-d", self.classes,
                        "-cp", self.cp, self.home / "tools/harness/PortTool.java"], check=True, cwd=self.home)

    def convert(self, *jobs):
        result, batch = [], []
        for job in jobs:
            args = list(map(str, job))
            require(args[0] in ("b2j", "j2b") and Path(args[-1]).resolve().is_relative_to(self.home),
                    "Expected a DX conversion inside the private workspace")
            source = Path(args[-2]).resolve()
            require(source.is_relative_to(self.home) or source.is_relative_to(DX)
                    or source == MEDIA / "genha-v2/Tama02.waz", f"Unexpected converter input {source}")
            if len(subprocess.list2cmdline(batch + args)) > 19000:
                result.append(self._run(batch))
                batch = []
            batch.extend([*args, ";"])
        if batch:
            result.append(self._run(batch))
        return "\n".join(result)

    def _run(self, jobs):
        cmd = ["java", self.temp, "-XX:-UsePerfData", "-Xmx2500m", "-XX:ActiveProcessorCount=2",
               "-cp", self.cp, "PortTool", *jobs]
        done = subprocess.run(cmd, text=True, encoding="utf-8", errors="replace", cwd=self.home, capture_output=True)
        require(not done.returncode and "FAIL" not in done.stdout, done.stdout[-2800:] + done.stderr[-1500:])
        return done.stdout

    def load(self, path):
        file = Path(path)
        if file.is_relative_to(self.vanilla) and not file.exists():
            file.parent.mkdir(parents=True, exist_ok=True)
            self.convert(["b2j", "bsdx", stock(file.name.removesuffix(".json")), file])
        return json.loads(file.read_bytes())

    def effect_map(self):
        # The PC reference uses an unpublished disassembly. The same mapping is present in
        # the named v2 effect actions, including the parents which emit child effects.
        from pilots.trio.actions import effects

        path = self.home / "work/Tama02.waz.json"
        if not path.exists():
            self.convert(["b2j", "bsdx", MEDIA / "genha-v2/Tama02.waz", path])
        return effects({2: self.load(path)})
