"""Read the local SLPM-65904 Hell tables, five arenas and their campaign soundtrack.

No unpack directory is required. Only the requested ALLPAC members and ten
AFS entries enter memory, one track at a time. The original disc is read-only.
"""
from collections import Counter
from dataclasses import dataclass
from io import BytesIO
from pathlib import Path
import struct
import subprocess

import numpy as np
from PIL import Image

from prepare import Disc, cstring, decode_mzx, require
from pilots.trio.sprites import decode_sheet, decode_tile, split_mrg


# Keep the last fight first: these positions are the IDs used by the DX scripts.
ARENAS = ((35, "09_01_00"), (13, "04_02_00"), (17, "08_00_00"), (29, "05_03_00"), (30, "16_00_00"))
MAPS = tuple("bfe_" + code for _, code in ARENAS)
MAP_KEY = MAPS[0]
MAP_BASE = 509
BGM_BASE = 115
# AFS index, DX filename stem, BGMINFO title, ADX loop start/end in stereo sample frames.
# The disc has its own sample-accurate ADX loops. The PC table's 1/100 s
# values cannot reproduce the individual joins on the PS2 soundtrack.
TRACKS = (
    (25, "NXBFHELL", "運命の皮肉", 1178592, 3840732),
    (2, "NXBF03", "のんきな面々", 0, 1547944),
    (7, "NXBF08", "疑心暗鬼", 0, 1842611),
    (11, "NXBF12", "パンドラの箱", 363808, 2407475),
    (20, "NXBF21", "電子の世界へようこそ", 482688, 2495204),
    (21, "NXBF22", "トランス･バイヴレーション", 322144, 1610104),
    (22, "NXBF23", "踊る脳", 170816, 2558516),
    (23, "NXBF24", "ブレイン・ショック", 328992, 2055552),
    (24, "NXBF25", "マシン・パントマイム", 354080, 2125078),
    (26, "NXBF27", "リバイアサン", 830208, 3295658),
)
BGM_ROWS = tuple((key, title, first, 100) for _, key, title, first, _ in TRACKS)
BGM_ROW = BGM_ROWS[0]
MUSIC = {source: BGM_BASE + index for index, (source, *_) in enumerate(TRACKS)}


def _reader(image):
    members = image.allpac()
    lookup = {m.name: m for m in members}
    counts = Counter(m.name for m in members)

    def read(name):
        require(counts[name] == 1 and lookup[name].size <= 8 * 1024 * 1024, "Unexpected disc member: " + name)
        return image.read(lookup[name])
    return read


def _hell_rows(image, read):
    # The PS2 executable has 35 records at 0x3102C0. 1A5294 sends the
    # zero-based song at +F4 through 13AFA0 to the AFS player at 111998.
    exe = image.files["SLPM_659.04"]
    table = image.read(exe.child("Hell", 0, 0x2112C0, 35 * 0x150))
    names = image.read(exe.child("units", 0, 0x23625C - 73 * 0x214, 80 * 0x214))
    result = []
    for index in range(35):
        offset = index * 0x150
        code = cstring(table[offset + 200:offset + 232])
        song, = struct.unpack_from("<i", table, offset + 0xF4)
        require(song in MUSIC and len(code) == 8 and code.replace("_", "").isdigit(), "Unexpected Hell table")
        enemies = []
        raw = struct.unpack_from("<10i", table, offset + 0x120)
        for unit, count in zip(raw[:5], raw[5:], strict=True):
            if unit == -1:
                continue
            require(0 <= unit < 80 and count > 0, f"Bad opponent in stage {index + 1}")
            name = cstring(names[unit * 0x214:unit * 0x214 + 260])
            enemies.append(dict(id=unit, name=name, count=count))
        source = read(code + ".MAP")
        # Hell 1A526C reads the center block, then subtracts 15 from X.
        # The preceding 16 entries are a shuffled pool for enemy deployment.
        center = struct.unpack_from("<ii", source, 921)
        result.append(dict(stage=index + 1, map=code, bgm=song, dxBgm=MUSIC[song], enemies=enemies,
                           player=(center[0] - 15, center[1]), center=center))
    require({r["bgm"] for r in result} == set(MUSIC), "Missing Hell tracks")
    require([r["id"] for r in result[-1]["enemies"]] == [0, 74, 79], "Wrong final Hell opponents")
    for number, code in ARENAS:
        require(result[number - 1]["map"] == code, f"Changed SLPM-65904 arena {number}")
    return result


def hell_rows(disc: Path):
    with Disc(disc) as image:
        return _hell_rows(image, _reader(image))


def _expand(data, width, count):
    """Repeated tokens are followed by a uint16 run length. An all-ones token terminates the stream."""
    require(width in (1, 2) and len(data) >= width, "Invalid map token size")
    end = (1 << (8 * width)) - 1
    pos = 0
    values = []
    while pos + width <= len(data):
        value = int.from_bytes(data[pos:pos + width], "little")
        pos += width
        if value == end:
            require(pos == len(data) and len(values) == count, "Wrong map stream extent")
            return values
        repeat = 1
        if data[pos:pos + width] == data[pos - width:pos]:
            require(pos + width + 2 <= len(data), "Truncated map run")
            repeat, = struct.unpack_from("<H", data, pos + width)
            pos += width + 2
        require(0 < repeat <= count - len(values), "Map run outside the field")
        values.extend([value] * repeat)
    raise ValueError("Unterminated map stream")


@dataclass(frozen=True)
class Terrain:
    width: int
    height: int
    camera: tuple
    points: tuple
    center: tuple
    tiles: list
    flags: list
    foreground: str
    background: str
    background_size: tuple
    objects: str
    placements: tuple

    def open_at(self, x, y):
        left, top, right, bottom = self.camera
        return (left <= x < right and top <= y < bottom
                and self.flags[(y // 16) * (self.width // 16) + x // 16] == 0)


def terrain(raw):
    require(len(raw) >= 3149 and raw[:9] == b"MapVer01\0", "Expected a MapVer01 field")
    w, h, left, top, right, bottom = struct.unpack_from("<6i", raw, 529)
    require(0 <= left < right <= w <= 4096 and 0 <= top < bottom <= h <= 4096
            and not w % 16 and not h % 16, "Unknown map dimensions")
    n = (w // 16) * (h // 16)
    a, b, c, d, end = struct.unpack_from("<5I", raw, 3129)
    require(3149 == a < b < c < d < end == len(raw) and b + 4 <= c, "Invalid map directory")
    tiles = _expand(raw[a:b], 2, n)
    flags = _expand(raw[c:d], 1, n)
    require(set(flags) <= {0, 1, 3, 5} and not any(_expand(raw[d:end], 1, n)),
            "Unexpected terrain layers")
    places, = struct.unpack_from("<I", raw, b)
    require(4 + 10 * places == c - b, "Invalid object directory")
    objects = tuple(struct.iter_unpack("<Hii", raw[b + 4:c]))
    points = tuple(pt for pt in struct.iter_unpack("<ii", raw[793:921]) if pt != (-999, -999))
    center = struct.unpack_from("<ii", raw, 921)

    def name(offset):
        filename = cstring(raw[offset:offset + 260])
        if not filename:
            return ""
        require(filename.lower().startswith("bmp\\map\\"), "Unexpected MAP resource path")
        return filename.rsplit("\\", 1)[1].rsplit(".", 1)[0].upper()

    require(not any(name(offset) for offset in range(1309, 3129, 260)), "Unexpected additional background")
    result = Terrain(w, h, (left, top, right, bottom), points, center, tiles, flags, name(9), name(1049),
                     struct.unpack_from("<ii", raw, 673), name(269), objects)
    require(points and all(result.open_at(*p) for p in (*points, center)), "Blocked original spawn or center")
    return result


def _sheet(raw):
    header, *tiles = split_mrg(raw)
    width, height, tw, th, nx, ny, kind, mode = struct.unpack_from("<8H", header)
    if kind != 3:
        return decode_sheet(raw)
    # Map HEP tiles have local 16-entry palettes, unlike the 256-entry
    # portraits. The full 128x128 data is present even in partial edge tiles.
    require((tw, th, mode) == (128, 128, 0) and 0 < width <= 4096 and 0 < height <= 4096
            and nx == (width + 127) // 128 and ny == (height + 127) // 128
            and len(header) == 16 + nx * ny, "Unknown map HEP layout")
    require(len(tiles) == nx * ny, "Incomplete map HEP grid")
    result = Image.new("RGBA", (width, height))
    for index, compressed in enumerate(tiles):
        body = decode_mzx(compressed)
        require(len(body) == 8288 and body[:4] == b"HEP\0" and struct.unpack_from("<II", body, 20) == (128, 128),
                "Unknown map HEP tile")
        palette = np.frombuffer(body[-64:], np.uint8).reshape(16, 4)
        block = decode_tile(body[32:-64], tw, th, palette)
        result.paste(block, ((index % nx) * tw, (index // nx) * th))
    return result


def _draw_objects(field, background, read):
    if not field.placements:
        return
    # In these arenas every referenced object has a single still pose and
    # no hit rectangles. Bake the original CHP cuts into the original layer,
    # leaving no DX map-object or projectile registration to borrow.
    base = field.objects
    index = read(base + ".SPR")
    sheet = _sheet(read(base + ".GRP"))
    act, chp, dat, hit, _ = split_mrg(decode_mzx(read(base + ".MZX")))
    count, = struct.unpack_from("<H", index, len(index) - 514)
    require(index[:2] == b"\x01\x00" and cstring(index[2:-514]).upper() == base
            and len(dat) == count * 24 and not any(hit), "Unexpected map object bank")
    parts = list(struct.iter_unpack("<H8hH", chp))
    frames = []
    cursor = 0
    for length, flags, pad, mirror, hits, *_ in struct.iter_unpack("<HHIHB5sII", dat):
        require((flags, pad, mirror, hits) == (0, 0, 0, 0), "Non-static map object")
        frames.append(parts[cursor:cursor + length])
        cursor += length
    require(cursor == len(parts), "Missing map object cuts")
    sequence = list(struct.iter_unpack("<HHi", act))
    steps = index[-512:]
    for number, x, y in field.placements:
        require(number < len(steps) and steps[number] == 1, "Animated map object requires a separate sprite")
        frame, wait, _ = sequence[sum(steps[:number])]
        require(frame < len(frames) and not wait, "Unexpected map pose")
        for image, l, t, r, b, u, v, right, bottom, attr in frames[frame]:
            require(image == 0 and attr in (0, 4) and (r - l, b - t) == (right - u, bottom - v)
                    and 0 <= u < right <= sheet.width and 0 <= v < bottom <= sheet.height
                    and 0 <= x + l < x + r <= field.width and 0 <= y + t < y + b <= field.height,
                    "Unknown map cut geometry")
            background.alpha_composite(sheet.crop((u, v, right, bottom)), (x + l, y + t))


def _surface(field, read):
    source = _sheet(read(field.foreground + ".GRP"))
    require(source.width == field.width and source.height <= field.height, "Unexpected source atlas")
    # Four floors use a full sequential atlas. The sunset scene has a run
    # of 3,250 transparent tile 0 entries before its first full atlas row.
    offset = field.height - source.height
    skip = offset // 16 * (field.width // 16)
    require(offset % 16 == 0 and not any(field.tiles[:skip])
            and all(k == n for k, n in enumerate(field.tiles[skip:])), "Non-sequential map atlas")
    if skip:
        require(not source.crop((0, 0, 16, 16)).getbbox(), "Expected an empty first chip")
    if field.background:
        backdrop = _sheet(read(field.background + ".GRP"))
        # Preserve the visible backing plane only. The sunset sheet contains
        # unused red padding below the sky, starting outside its 448px viewport.
        bw, bh = field.background_size
        require(bw == field.width and 0 < bh <= field.height, "Unexpected backdrop viewport")
        plane = backdrop.crop((0, 0, backdrop.width, min(bh, backdrop.height)))
        result = Image.new("RGBA", (field.width, field.height))
        result.paste(plane.resize((bw, bh), Image.Resampling.BILINEAR), (0, 0))
        result.alpha_composite(source, (0, offset))
    else:
        require(not skip, "Missing backdrop")
        result = source
    _draw_objects(field, result, read)
    require(result.getextrema()[3] == (255, 255), "Unresolved transparency in composed arena")
    return result.convert("RGB")


def map_bytes(key, field):
    """Emit the native DX 16-pixel grid, original camera rectangle and original deployment points."""
    cols, rows = field.width // 16, field.height // 16
    data = bytearray(b"MAPDATA VER-0.90\0")
    data.extend(struct.pack("<ii", cols, rows))
    for i, flag in enumerate(field.flags):
        # DX stores the two bytes in reverse order. The second PS2 flag
        # plane is empty for all five selected fields.
        data.extend(struct.pack("<iiBB", i % cols * 16, i // cols * 16, 0, flag))
    data.extend(struct.pack("<5i", 1, *field.camera))
    data.extend(struct.pack("<i", len(field.points)))
    for point in field.points:
        data.extend(struct.pack("<2i", *point))
    data.extend(struct.pack("<3i", 1, *field.center))
    data.extend(bytes(3 * 4))  # No separate DX slope or wall-segment records.
    data.extend(struct.pack("<B5i", 0, 100, 100, 100, 0, 0) * 8)
    data.extend(bytes(9 * 4))  # Static source props were already composited.
    data.extend((key + "_f.png\0\0").encode("ascii"))
    return bytes(data)


def _encode(image, format_name):
    data = BytesIO()
    image.save(data, format=format_name)
    return data.getvalue()


def _arena(read, code):
    key = "bfe_" + code
    field = terrain(read(code + ".MAP"))
    floor = _surface(field, read)
    # This is the PS2 menu thumbnail, not a crop of the level or a combat radar.
    preview = _sheet(read(code + ".MPS"))
    require(preview.size == (160, 120), "Unknown PS2 menu image")
    thumbnail = preview.convert("RGB").resize((64, 48), Image.Resampling.LANCZOS)
    return {key + ".map": map_bytes(key, field),
            key + "_f.png": _encode(floor, "PNG"),
            "T_" + key + ".bmp": _encode(thumbnail, "BMP")}


def _music(image, read):
    info = read("BGMINFO.DAT")
    bank = image.files["BGM.AFS"]
    header = image.read(bank.child("directory", 0, 0, 2048))
    require(struct.unpack_from("<4sI", header) == (b"AFS\0", 53) and len(info) == 30 * 68,
            "Unexpected SLPM-65904 music table")
    start, size = struct.unpack_from("<II", header, 8 + 53 * 8)
    require(size == 53 * 48, "Unexpected AFS name table")
    names = image.read(bank.child("titles", 0, start, size))
    for index, key, title, first, end in TRACKS:
        original = cstring(info[index * 68:index * 68 + 64])
        filename = cstring(names[index * 48:index * 48 + 32])
        require(original == f"{index + 1:02}：{title}.wav" and filename == f"{index + 1:02}.adx",
                "Changed BFE music identity")
        offset, size = struct.unpack_from("<II", header, 8 + index * 8)
        require(128 <= size <= 8 * 1024 * 1024, "Unexpected track length")
        adx = image.read(bank.child(filename, index, offset, size))
        yield key, adx, first, end


def _vorbis(adx, first, end):
    # ADX packs 32 samples into a 36-byte stereo block. The loop's final
    # block is rounded up on disc; preserve the exact sample endpoint in DX.
    magic, header_size, encoding, block, bits, channels, rate, samples = struct.unpack_from(">HH4BII", adx)
    require((magic, encoding, block, bits, channels, rate) == (0x8000, 3, 18, 4, 2, 24000)
            and 0 <= first < end <= samples, "Unknown ADX stream")
    begin = header_size + 4
    _, enabled, loop, start_sample, start_byte, end_sample, end_byte = struct.unpack_from(">HHIIIII", adx, 32)
    require((enabled, loop, start_sample, end_sample) == (1, 1, first, end)
            and start_byte == begin + first // 32 * 36 and end_byte == begin + (end + 31) // 32 * 36
            and end_byte <= len(adx), "Changed ADX loop markers")
    # No resampling, gain, silence padding or crossfade. First pass = [0,end),
    # and every subsequent loop is [first,end) via the DX BGM.dat row.
    cmd = ["ffmpeg", "-nostdin", "-v", "error", "-threads", "1", "-f", "adx", "-i", "pipe:0",
           "-map", "0:a:0", "-map_metadata", "-1", "-af", f"atrim=end_sample={end}",
           "-c:a", "libvorbis", "-q:a", "7", "-bitexact", "-f", "ogg", "pipe:1"]
    ogg = subprocess.run(cmd, input=adx, stdout=subprocess.PIPE, check=True, timeout=90).stdout
    page = ogg.rfind(b"OggS")
    require(ogg.startswith(b"OggS") and ogg[28:35] == b"\x01vorbis"
            and struct.unpack_from("<BI", ogg, 39) == (2, rate)
            and page >= 35 and page + 27 <= len(ogg) and ogg[page + 5] & 4
            and struct.unpack_from("<Q", ogg, page + 6)[0] == end, "Changed Vorbis duration or sample rate")
    return ogg


def collect(disc: Path) -> dict[str, bytes]:
    """Collect five complete map layers and all ten tracks used by the 35 Hell fights."""
    with Disc(disc) as image:
        read = _reader(image)
        _hell_rows(image, read)
        assets = {}
        for _, code in ARENAS:
            assets.update(_arena(read, code))
        for key, adx, first, end in _music(image, read):
            assets[key + ".ogg"] = _vorbis(adx, first, end)
        return assets
