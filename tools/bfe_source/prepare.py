"""Read the user's SLPM-65904 ISO and the PC localization assets without modifying either."""
import argparse
from dataclasses import asdict, dataclass
from hashlib import sha256
from io import BytesIO
import json
from pathlib import Path
import re
import struct
import subprocess

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[2]
DISC = Path(r"D:\BDY\[PS2] BALDR FORCE EXE\[SLPM-65904] BALDR FORCE EXE")
PC = Path(r"D:\Code\BALDRFORCEReforge\source\BaldrForceCN_Runtime\src\assets")
LOCAL = ROOT / "src/main/resources/game/bfe"
MEDIA = Path(r"D:\BDY\NeXAS_Resources\bfe_resources")
SECTOR = 2048
CATEGORIES = ["攻击", "回避", "迎击", "超技发动", "轻伤", "重伤", "起身恢复", "战斗开始", "胜利", "被击破", "挑衅", "其他"]


def require(condition, message):
    if not condition:
        raise ValueError(message)


def digest(data):
    return sha256(data).hexdigest()


def json_bytes(value):
    return (json.dumps(value, ensure_ascii=False, indent=2) + "\n").replace("\n", "\r\n").encode()


def cstring(data):
    return data.partition(b"\0")[0].decode("cp932")


@dataclass(frozen=True)
class Member:
    name: str
    index: int
    offset: int
    size: int

    def child(self, name, index, offset, size):
        require(0 <= offset < self.size and 0 < size <= self.size - offset, f"Bad range {name} in {self.name}")
        return Member(name, index, self.offset + offset, size)


class Disc:
    def __init__(self, path):
        if path.is_dir():
            path, = [p for p in path.iterdir() if p.suffix.lower() in (".iso", ".mdf")]
        self.path = path
        self.image = Member(path.name, -1, 0, path.stat().st_size)

    def __enter__(self):
        self.stream = self.path.open("rb")
        try:
            self.files = self.directory()
            require("SLPM_659.04" in self.files, "Expected SLPM-65904")
        except Exception:
            self.stream.close()
            raise
        return self

    def __exit__(self, *exc):
        self.stream.close()

    def read(self, member):
        self.stream.seek(member.offset)
        data = self.stream.read(member.size)
        require(len(data) == member.size, f"Truncated {member.name}")
        return data

    def directory(self):
        pvd = self.read(self.image.child("PVD", 0, 16 * SECTOR, SECTOR))
        require(pvd[:7] == b"\x01CD001\x01", "Expected 2048-byte ISO-9660 data sectors")

        def entry(record, name):
            sector, _, size = struct.unpack_from("<III", record, 2)
            return self.image.child(name, -1, sector * SECTOR, size)

        root = self.read(entry(pvd[156:], "/"))
        pos = 0
        files = {}
        while pos < len(root):
            size = root[pos]
            if not size:
                pos += SECTOR - pos % SECTOR
                continue
            record = root[pos:pos + size]
            require(len(record) == size and size >= 34, "Bad ISO directory record")
            if not record[25] & 2:
                name = record[33:33 + record[32]].decode("ascii").split(";")[0]
                files[name] = entry(record, name)
            pos += size
        return files

    def allpac(self):
        names = self.read(self.files["ALLPAC.NAM"])
        headers = self.read(self.files["ALLPAC.HED"])
        archive = self.files["ALLPAC.MRG"]
        result = []
        # The HED extends beyond the indexed NAM records. Keep duplicate names in physical order.
        for index, (raw,) in enumerate(struct.iter_unpack("32s", names)):
            if not any(raw):
                break
            name = cstring(raw[:30])
            low, bank, sectors, low_size = struct.unpack_from("<4H", headers, 8 * index)
            require(bank & 0x0fff == 0, f"Unknown offset encoding at {index}")
            offset = ((bank >> 12) * 65536 + low) * SECTOR
            allocated = sectors * SECTOR
            size = allocated - ((allocated - low_size) % 65536)
            require(allocated - SECTOR <= size <= allocated, f"Bad sector count at {index}")
            result.append(archive.child(name, index, offset, size))
        return result

    def aliases(self):
        archive = self.files["SE_NAM.MRG"]
        header = self.read(archive.child("name records", 0, 0, 32))
        require(header[:8] == b"mrgd00\x03\x00", "Unexpected SE_NAM.MRG")
        sector, extra, _, size = struct.unpack_from("<4H", header, 24)
        data = self.read(archive.child("VSE aliases", 2, 32 + sector * SECTOR + extra, size))
        return [cstring(row[:28]) for (row,) in struct.iter_unpack("32s", data)]

    def voices(self):
        archive = self.files["VSE.AFS"]
        signature, count = struct.unpack("<4sI", self.read(archive.child("header", 0, 0, 8)))
        require(signature == b"AFS\0", "Unexpected VSE.AFS")
        ranges = self.read(archive.child("ranges", 0, 8, 8 * (count + 1)))
        start, size = struct.unpack_from("<II", ranges, count * 8)
        names = self.read(archive.child("filenames", 0, start, size))
        require(size == count * 48, "Unexpected AFS name table")
        for i in range(count):
            name = cstring(names[48*i:48*i+32])
            if re.fullmatch(r"Tooru[0-9]{4}[AB]?\.adx", name):
                yield archive.child(name, i, *struct.unpack_from("<II", ranges, 8 * i))


def pc_equipment(path):
    with path.open("rb") as stream:
        magic, count, compression = struct.unpack("<4sII", stream.read(12))
        require(magic == b"PACw" and compression == 0, "Expected uncompressed PC Update.pac")
        for i in range(count):
            raw, offset, size, stored = struct.unpack("<64sIII", stream.read(76))
            if cstring(raw).lower() == "equipmentinfo.dat":
                require(size == stored and offset >= 12 + count * 76, "Bad PC equipment row")
                stream.seek(offset)
                data = stream.read(size)
                require(len(data) == size, "Truncated PC equipment row")
                return Member(cstring(raw), i, offset, size), data
    raise ValueError("Missing EquipmentInfo.DAT in PC Update.pac")


def transcode(adx):
    channels, rate, samples = struct.unpack_from(">BII", adx, 7)
    require((channels, rate) == (1, 24000) and samples > 0, "Unexpected ADX format")
    # FFmpeg flags the final partial 128-frame demux packet on pipes. Check every frame boundary ourselves.
    require(adx[:7] == b"\x80\x00\x00\x24\x03\x12\x04" and
            len(adx) == 40 + 18 * ((samples + 31) // 32 + 1) and
            adx[-18:] == b"\x80\x01\x00\x0e" + bytes(14), "Bad ADX header, length or end marker")

    def ffmpeg(data, input_format, output):
        cmd = ["ffmpeg", "-v", "error", "-nostdin", "-f", input_format, "-i", "pipe:0",
               "-map_metadata", "-1", *output, "pipe:1"]
        return subprocess.run(cmd, input=data, stdout=subprocess.PIPE, check=True).stdout

    ogg = ffmpeg(adx, "adx", ["-c:a", "libvorbis", "-q:a", "5", "-bitexact", "-f", "ogg"])
    pcm = ffmpeg(ogg, "ogg", ["-f", "s16le"])
    identification = ogg.index(b"\x01vorbis") + 11
    require(struct.unpack_from("<BI", ogg, identification) == (1, rate), "Unexpected OGG metadata")
    require(abs(len(pcm) // 2 - samples) <= 1024 and any(pcm), "Unexpected OGG duration or silent decode")
    return ogg, round(samples / rate, 3)


def voice_assets(disc, data):
    groups = {}
    for bank, expected in (("TOORU.DAT", 20), ("TOORU2.DAT", 9)):
        raw = data["ps2/dat/" + bank]
        require(len(raw) == 48 * 32, f"Bad table size for {bank}")
        before = len(groups)
        for i, (row,) in enumerate(struct.iter_unpack("32s", raw)):
            if row[0]:
                alias = cstring(row)
                key = Path(alias).stem.upper()
                require(key not in groups, f"Duplicate voice alias {alias}")
                groups[key] = (alias, bank, i // 4, i % 4)
        require(len(groups) - before == expected, f"Unexpected alias count in {bank}")
    aliases = disc.aliases()
    clips = []
    audio = {}
    for member in disc.voices():
        alias, bank, category, choice = groups.pop(aliases[member.index])
        adx = disc.read(member)
        ogg, seconds = transcode(adx)
        name = Path(member.name).with_suffix(".ogg").name
        audio["voice/" + name] = ogg
        clips.append(dict(afs=member.index, adx=member.name, alias=alias, bank=bank, category=category,
                          event=CATEGORIES[category], choice=choice, audio=name, seconds=seconds,
                          sourceSha=digest(adx), oggSha=digest(ogg)))
    require(not groups and len(audio) == 29 and [c["afs"] for c in clips] == list(range(435, 464)),
            "Incomplete Tooru voice join")
    data["ps2/voice-index.json"] = json_bytes(dict(disc="SLPM-65904", source="VSE.AFS / ALLPAC.MRG / SE_NAM.MRG",
                                                  audio="24 kHz mono Ogg Vorbis", categories=CATEGORIES, clips=clips))
    return audio


def decode_mzx(data):
    """Decode 16-bit HuneX tokens, with a circular dictionary of the last 64 literal words."""
    require(data[:4] == b"MZX0", "Expected MZX0")
    size, = struct.unpack_from("<I", data, 4)
    require(0 < size <= 16 * 1024 * 1024, "Invalid MZX size")
    stream = BytesIO(data[8:])
    literals = [0] * 64
    words = []
    cursor = reset = 0
    while 2 * len(words) < size:
        token, = stream.read(1)
        code = token & 3
        parameter = token >> 2
        if code == 2:
            words.append(literals[parameter])
        elif code == 3:
            for _ in range(parameter + 1):
                value, = struct.unpack("<H", stream.read(2))
                words.append(value)
                literals[cursor] = value
                cursor = (cursor + 1) % 64
        elif code == 1:
            distance, = stream.read(1)
            require(distance < len(words), "MZX back-reference before start")
            for _ in range(parameter + 1):
                words.append(words[-distance - 1])
        else:
            words.extend([words[-1] if reset else 0] * (parameter + 1))
        reset += 1 if code == 2 else parameter + 1
        if reset >= 4096:
            reset = 0
    # HEP/CLUT tiles may finish partway through the final instruction.
    require(not stream.read(1), "Unexpected MZX trailer")
    return struct.pack(f"<{len(words)}H", *words)[:size]


def portrait(disc):
    row, = [r for r in disc.allpac() if r.name == "ST_TORU100.BMP"]
    raw = disc.read(row)
    require(raw[:8] == b"mrgd00\x02\x00", "Unexpected portrait container")
    header_len = struct.unpack_from("<H", raw, 14)[0]
    offset, _, size = struct.unpack_from("<3H", raw, 18)
    header = raw[24:24 + header_len]
    require(struct.unpack_from("<4H", header) == (48, 128, 64, 128), "Unexpected portrait dimensions")
    pixels = decode_mzx(raw[24 + offset:24 + offset + size])
    require(len(pixels) == 64 * 128, "Unexpected portrait tile")
    # CSM1 CLUT swaps bits 3 and 4. The first 48 rows are the neutral face, followed by mouth overlays.
    palette = list(struct.iter_unpack("4B", header[16:1040]))
    rgba = []
    for y in range(48):
        for index in pixels[y * 64:y * 64 + 48]:
            r, g, b, a = palette[(index & 0xe7) | ((index & 8) << 1) | ((index & 16) >> 1)]
            rgba.append((r, g, b, min(255, round(a * 255 / 127))))
    image = Image.new("RGBA", (48, 48))
    image.putdata(rgba)
    for x in (0, 47):
        for y in range(48):
            if image.getpixel((x, y))[:3] == (0, 0, 0):
                ImageDraw.floodfill(image, (x, y), (0, 0, 0, 0))
    output = BytesIO()
    image.save(output, format="PNG")
    return row, output.getvalue()


def gather(disc, pc):
    files, records = {}, []

    def add(destination, source, item, data):
        require(destination not in files, f"Duplicate output {destination}")
        files[destination] = data
        records.append(dict(path=destination, source=source, **asdict(item), sha256=digest(data)))

    wanted = {"TOORU.WAZ": "waz/TOORU.WAZ", "TAMA.DAT": "dat/Tama.dat",
              "EQUIPMENTINFO.DAT": "dat/EquipmentInfo.DAT", "TOORU.DAT": "dat/TOORU.DAT",
              "TOORU2.DAT": "dat/TOORU2.DAT", "TOORU.CPU": "cpu/TOORU.CPU",
              "TOORU.SPR": "spr/TOORU.SPR", "TOORU.MZX": "spr/TOORU.MZX"}
    for row in disc.allpac():
        if row.name == "TOORU001.GRP":
            dest = f"grp/{row.index}-{row.name}"
        elif row.name in wanted:
            dest = wanted.pop(row.name)
        else:
            continue
        add("ps2/" + dest, "ALLPAC.MRG", row, disc.read(row))
    require(not wanted, f"Missing PS2 entries {wanted}")
    row, data = pc_equipment(pc / "Update.pac")
    add("pc/dat/EquipmentInfo.DAT", "Update.pac", row, data)
    for name in ("Dat/Waza/TOORU.WAZ", "Dat/Cpu/genha.cpu", "BMP/Hell/hell_Menu03.grp", "BMP/Hell/Font.grp"):
        path = pc / name
        data = path.read_bytes()
        add("pc/" + path.suffix[1:].lower() + "/" + path.name, name,
            Member(path.name, -1, 0, len(data)), data)
    media = voice_assets(disc, files)
    row, png = portrait(disc)
    media["image/ST_TORU100.png"] = png
    files["ps2/portrait-index.json"] = json_bytes(dict(**asdict(row), sha256=digest(disc.read(row)),
                                                        png="image/ST_TORU100.png", pngSha256=digest(png)))
    files["source-index.json"] = json_bytes(dict(disc=disc.path.name, pc=str(pc), entries=records))
    return files, media


def publish(root, contents, *, check=False):
    require(root.absolute() == root.resolve(), f"Output root is redirected {root}")
    pending = []
    for name, data in contents.items():
        dest = root / name
        require(dest.resolve().is_relative_to(root) and dest.absolute() == dest.resolve(), f"Outside root {dest}")
        if dest.exists():
            if dest.read_bytes() != data:
                raise FileExistsError(f"Different content at {dest} (incoming {digest(data)})")
        else:
            pending.append((dest, data))
    if not check:
        for path, data in pending:
            path.parent.mkdir(parents=True, exist_ok=True)
            with path.open("xb") as stream:
                stream.write(data)
    return len(pending)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--disc", type=Path, default=DISC)
    parser.add_argument("--pc", type=Path, default=PC)
    parser.add_argument("--check", action="store_true", help="Verify inputs and report missing files without writing")
    options = parser.parse_args()
    with Disc(options.disc) as disc:
        files, media = gather(disc, options.pc)
    missing = publish(MEDIA, media, check=True) + publish(LOCAL, files, check=True)
    if not options.check:
        publish(MEDIA, media)
        publish(LOCAL, files)
    print(f"{len(files)} local files, {len(media) - 1} verified Ogg Vorbis files and 1 portrait, "
          f"{missing} {'missing' if options.check else 'created'}")
    return int(options.check and missing > 0)


if __name__ == "__main__":
    raise SystemExit(main())
