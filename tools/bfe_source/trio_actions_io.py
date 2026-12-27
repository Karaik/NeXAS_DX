"""Use the project's compiled DX codecs in the read-only BsdxModKit PortTool harness."""
import json
import os
from pathlib import Path
import runpy
import struct
import subprocess
from tempfile import TemporaryDirectory

from prepare import MEDIA, ROOT, SECTOR, cstring, require


WORK = ROOT / "target/bfe-trio-tmp/actions/v4"
DEST = MEDIA / "trio/actions"
SPRITES = MEDIA / "trio/sprites"
DX = ROOT / "src/main/resources/game/bsdx"
KIT = Path(os.environ.get("BSDX_MOD_KIT", ROOT.parent / "BsdxModKit")) / "tools"


def tooru_config(kit):
    """Use one Tooru layout for both conversion and cache validation."""
    modern = kit.parent / "mods/mechs/tooru/mech_config.py"
    legacy = kit.parent / "mods/phase3b_tooru/mech_config.py"
    for path in (modern, legacy):
        if path.exists() or path.is_symlink():
            require(path.is_file(), f"Expected a Tooru configuration file at {path}")
            return path
    raise ValueError(f"Missing BsdxModKit Tooru configuration. Checked {modern} and {legacy}")


def tooru_templates(kit, skills):
    path = tooru_config(kit)
    try:
        table = runpy.run_path(str(path)).get("TEMPLATE")
    except (SyntaxError, ImportError, OSError) as exc:
        raise ValueError(f"Cannot load {path}: {exc}") from exc
    require(isinstance(table, dict), f"Expected a TEMPLATE dictionary in {path}")
    for skill in skills:
        slot = table.get(skill)
        require(type(slot) is int and 0 <= slot < 153,
                f"Expected a Kou weapon slot 0..152 at TEMPLATE[{skill}] in {path}")
    return table


def read_json(path):
    return json.loads(path.read_text(encoding="utf-8"))


def baseline():
    builds = ROOT / "target/bfe-playable-builds"
    latest = Path(read_json(builds / "latest.json")["assetRoot"])
    if not (latest / "Genha.waz").exists():
        return latest
    # A later integrated build may already include our tails. Locate the
    # unmodified Tooru stage by its exact shared file prefixes for a rebuild.
    names = ("Tama02.waz", "Tama04.waz", "Laser.waz")
    combined = {n: (latest / n).read_bytes() for n in names}
    for candidate in sorted(builds.glob("run_*/tooru/assets"), reverse=True):
        if (candidate / "Genha.waz").exists() or not (candidate / "Tooru.waz").is_file():
            continue
        if all((candidate / n).is_file() and combined[n].startswith((candidate / n).read_bytes())
               for n in names):
            return candidate
    raise ValueError("Missing Tooru-only stage under target. Pass --assets pointing to the original build.")


def codec_libraries():
    """The cache and the PortTool JVM must see exactly the same dependency list."""
    repo = ROOT / ".mvn/repository"
    return tuple(repo / lib for lib in (
        "cn/hutool/hutool-core/5.8.16/hutool-core-5.8.16.jar",
        "cn/hutool/hutool-json/5.8.16/hutool-json-5.8.16.jar",
        "org/slf4j/slf4j-api/1.7.36/slf4j-api-1.7.36.jar",
        *(f"com/fasterxml/jackson/core/jackson-{n}/2.13.4/jackson-{n}-2.13.4.jar"
          for n in ("core", "databind", "annotations"))))


class Codecs:
    def __init__(self, work=WORK):
        self.work = work
        self.temp = work / "bridge"
        self.temp.mkdir(parents=True, exist_ok=True)
        classes = ROOT / "target/classes"
        self.cp = os.pathsep.join(map(str, (self.temp, classes, *codec_libraries())))
        self.tmp_option = "-Djava.io.tmpdir=" + str(self.temp)
        harness = KIT / "harness/PortTool.java"
        require(harness.is_file(), f"Missing BsdxModKit tools at {KIT}")
        subprocess.run(["javac", "-J" + self.tmp_option, "-encoding", "UTF-8", "-d", self.temp,
                        "-cp", self.cp, harness], check=True, cwd=self.temp)

    def run(self, jobs):
        if jobs:
            args = [a for job in jobs for a in (*job, ";")]
            subprocess.run(["java", self.tmp_option, "-Dfile.encoding=UTF-8", "-Xmx5g",
                            "-cp", self.cp, "PortTool", *args], check=True, cwd=self.temp)

    def decode(self, sources):
        # A decoded shared WAZ can exceed 25 MiB. Keep no per-build JSON
        # copies, and never reuse stale parser results after a codec change.
        with TemporaryDirectory(dir=self.work, prefix="decode-") as tmp:
            result = {name: Path(tmp) / f"{i}.json" for i, name in enumerate(sources)}
            self.run([("b2j", "bsdx", path, result[name]) for name, path in sources.items()])
            return {name: read_json(path) for name, path in result.items()}

    def encode(self, files):
        # PortTool determines the codec from the output suffix. Only the
        # caller publishes the returned bytes, including explicit --preview.
        with TemporaryDirectory(dir=self.work, prefix="encode-") as tmp:
            jobs, result = [], {}
            for i, (filename, value) in enumerate(files.items()):
                require(Path(filename).name == filename, f"Unexpected output name {filename}")
                dump = Path(tmp) / f"{i}.json"
                dump.write_text(json.dumps(value, ensure_ascii=False), encoding="utf-8")
                result[filename] = Path(tmp) / filename
                jobs.append(("j2b", dump, result[filename]))
            self.run(jobs)
            return {name: path.read_bytes() for name, path in result.items()}


def sources(base):
    names = ("SeGroup.grp", "WazaGroup.grp", "SpriteGroup.grp", "Tooru.waz", "Tooru.mek",
             "Effect.waz", "Tama01.waz", "Tama02.waz", "Tama03.waz", "Tama04.waz",
             "Tama05.waz", "Laser.waz", "Bomb.waz")
    return {**{name: base / name for name in names},
            **{name: DX / name.split(".")[1] / name for name in ("Kou.waz", "Kou.mek", "Term.grp")}}


def disc_sounds(disc):
    """SE_NAM contains two SE banks terminated by empty records, then voice names."""
    data = disc.read(disc.files["SE_NAM.MRG"])
    info = disc.read(disc.files["SE.MSH"])
    bank = disc.read(disc.files["SE.MSB"])
    names = []
    for pos in (8, 16):
        sector, extra, _, size = struct.unpack_from("<4H", data, pos)
        start = 32 + sector * SECTOR + extra
        rows = [cstring(raw[:28]) for (raw,) in struct.iter_unpack("32s", data[start:start + size])]
        require(not rows[-1], "Missing SE name terminator")
        names.extend(rows[:-1])
    require(len(names) == len(set(names)) == struct.unpack_from("<I", info, 8)[0], "Bad SE table")
    sounds = {}
    for i, name in enumerate(names):
        size, _, offset, rate = struct.unpack_from("<4I", info, 12 + 16 * i)
        require(size > 0 and not size % 16 and offset + size <= len(bank) and rate > 0, name)
        sounds[name.lower()] = (rate, bank[offset:offset + size])
    return sounds


def sound_ogg(sound, work=WORK):
    rate, compressed = sound
    header = struct.pack(">4s4I", b"VAGp", 32, 0, len(compressed), rate) + bytes(28)

    def ffmpeg(data, kind, output):
        cmd = ["ffmpeg", "-v", "error", "-nostdin", "-f", kind, "-i", "pipe:0",
               "-map_metadata", "-1", *output, "pipe:1"]
        return subprocess.run(cmd, check=True, input=data, stdout=subprocess.PIPE, cwd=work).stdout

    ogg = ffmpeg(header + compressed, "vag", ["-c:a", "libvorbis", "-q:a", "5", "-bitexact", "-f", "ogg"])
    samples = ffmpeg(ogg, "ogg", ["-f", "s16le"])
    require(any(samples) and abs(len(samples) // 2 - len(compressed) * 28 // 16) < 2048, "SE decode")
    return ogg
