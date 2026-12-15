"""Extract verified speaker-zero cues from SLPM-65904. Run with --install to populate voice/story."""
import argparse
from html import escape
from pathlib import Path
import re
import struct
import subprocess

from prepare import DISC, MEDIA, ROOT, Disc, cstring, decode_mzx, digest, json_bytes, require

WORK = ROOT / "target/bfe-tmp/story"
STORY = MEDIA / "voice/story"
# The spoken column records the Japanese local ASR cross-check, not generated speech.
PICKS = {
    "500008": ("select", "よし、仕掛けるぞ"),
    "630062": ("select_alt", "ああ、任せておけ。"),
    "604020": ("initializer", "行くぞ"),
    "538030": ("initializer_alt", "よし"),
    "633004": ("lockon", "了解"),
    "646022": ("lockon_alt", "了解"),
    "743018": ("reinforce", "よし、俺も行くぞ！"),
    "674000": ("reinforce_alt", "始めるぞ"),
    "578016": ("reserve_name", "ソーマトールです"),
    "624040": ("reserve_name_alt", "トール、ソーマ・トールだ。"),
    "658042": ("reserve_chase", "待て！逃がすかよ！"),
    "508116": ("reserve_clash", "これで全部か"),
}
SCENES = {"select": "选机确认", "initializer": "初始化器", "lockon": "锁定", "reinforce": "增援"}


def script_index(disc):
    rows = {}
    line = re.compile(rb"\x0c\x00(.{4})\x0b\x00(.{4})((?:@[^\0]{0,20})?@v([0-9A-Za-z]{6})[^\0]*)\x00", re.S)
    for member in disc.allpac():
        if not member.name.endswith(".BIN"):
            continue
        for hit in line.finditer(disc.read(member)):
            if int.from_bytes(hit[2], "little") != len(hit[3]) + 1:
                continue
            code = hit[4].decode("ascii")
            speaker = int.from_bytes(hit[1], "little")
            if code in PICKS and code in rows:
                require(rows[code]["speaker"] == speaker, f"Conflicting speaker for {code}")
            rows.setdefault(code, dict(script=member.name, scriptIndex=member.index, textOffset=hit.start(3),
                                       speaker=speaker, text=hit[3].decode("cp932")))
    return rows


def archive_index(disc):
    index = {}
    for bank in ("VOICE", "VOICE2"):
        names = disc.read(disc.files[bank + ".NAM"])
        header = disc.read(disc.files[bank + ".HED"])
        archive = disc.files[bank + ".MRG"]
        for i in range(len(names) // 8):
            name = cstring(names[8 * i:8 * i + 8])
            if not name:
                continue
            low, extra, sectors, low_size = struct.unpack_from("<4H", header, 8 * i)
            offset = ((extra >> 12) * 65536 + low) * 2048 + (extra & 0xFFF)
            length = sectors * 2048 - (sectors * 2048 - low_size) % 65536
            if name in PICKS:
                require(name not in index, f"Duplicate story cue {name}")
            index[name] = bank, archive.child(name, i, offset, length)
    return index


def mzx_audio(data):
    require(data[:4] == b"MZX0", "Missing voice MZX")
    size = int.from_bytes(data[4:8], "little")
    require(0 < size < 16 * 1024 * 1024, "Invalid voice MZX length")
    # LV streams may end inside the last word run. Honor the declared byte count
    # after decoding that complete token, without relaxing the shared sprite reader.
    cursor, produced = 8, 0
    while produced < size:
        require(cursor < len(data), "Missing MZX token")
        command = data[cursor]
        kind = command & 3
        count = 1 if kind == 2 else (command >> 2) + 1
        cursor += 1 + (0, 1, 0, count * 2)[kind]
        produced += count * 2
    require(cursor <= len(data), "Truncated voice MZX")
    return decode_mzx(data[:4] + struct.pack("<I", produced) + data[8:cursor])[:size]


def ffmpeg(data, *args):
    cmd = ["ffmpeg", "-v", "error", "-nostdin", "-xerror", *args, "pipe:1"]
    return subprocess.run(cmd, input=data, stdout=subprocess.PIPE, check=True).stdout


def decode_lv(raw):
    require(raw[:2] == b"LV", "Missing LV header")
    lip_size = int.from_bytes(raw[2:4], "little")
    ahx = mzx_audio(raw[4 + lip_size:])
    require(ahx[:8] == b"\x80\x00\x00\x20\x10\x00\x00\x01" and ahx[30:36] == b"(c)CRI"
            and ahx[-16:] == b"\x80\x01\x00\x0cAHXE(c)CRI\x00\x00", "Unexpected CRI AHX")
    rate, samples = struct.unpack_from(">II", ahx, 8)
    require(rate == 24000 and samples > 0, "Invalid AHX rate or duration")
    # AHX omits Layer II padding. The MPEG-2 header describes 160 kb/s at
    # 22050 Hz (1044 bytes), while the game plays those samples at 24000 Hz.
    starts = [m.start() for m in re.finditer(b"\xff\xf5\xe0\xc0", ahx)]
    require(len(starts) == (samples + 1151) // 1152 and starts[0] == 36, "AHX frame count mismatch")
    starts.append(len(ahx) - 16)
    chunks = [ahx[a:b] for a, b in zip(starts, starts[1:])]
    require(all(4 < len(c) <= 1044 for c in chunks), "AHX frame size mismatch")
    stream = b"".join(chunk.ljust(1044, b"\0") for chunk in chunks)
    pcm = ffmpeg(stream, "-f", "mp3", "-i", "pipe:0", "-f", "s16le")
    require(len(pcm) == len(chunks) * 1152 * 2 and any(pcm), "AHX PCM mismatch")
    return pcm[:2 * samples]


def collect(disc):
    rows = script_index(disc)
    index = archive_index(disc)
    for name in ("578016", "624040"):
        require("相馬透" in rows[name]["text"] and rows[name]["speaker"] == 0, "Missing Tooru name anchor")
    clips, audio = [], {}
    for name, (scene, spoken) in PICKS.items():
        row = rows[name]
        require(row["speaker"] == 0, f"Unexpected speaker for {name}")
        bank, member = index[name]
        raw = disc.read(member)
        pcm = decode_lv(raw)
        ogg = ffmpeg(pcm, "-f", "s16le", "-ar", "24000", "-ac", "1", "-i", "pipe:0",
                     "-map_metadata", "-1", "-c:a", "libvorbis", "-q:a", "5", "-bitexact", "-f", "ogg")
        decoded = ffmpeg(ogg, "-f", "ogg", "-i", "pipe:0", "-f", "s16le")
        require(abs(len(decoded) - len(pcm)) <= 2048 and any(decoded), f"Invalid story OGG for {name}")
        filename = f"TooruStory{name}.ogg"
        audio[filename] = ogg
        key = scene.removesuffix("_alt")
        ordinal = 20 + list(SCENES).index(key) if key in SCENES else None
        clips.append(dict(id=name, scene=scene, ordinal=ordinal, **row, asr=spoken, bank=bank, index=member.index,
                          offset=member.offset, size=member.size, lvSha=digest(raw), audio=filename,
                          oggSha=digest(ogg), seconds=round(len(pcm) / 48000, 3)))
    return clips, audio


def listening_index(clips, directory):
    rows = []
    for clip in clips:
        key = clip["scene"].removesuffix("_alt")
        version = "备用" if clip["scene"].endswith("_alt") else "默认"
        use = f'{SCENES[key]} · {version} · {clip["ordinal"]}' if key in SCENES else "未采用"
        src = escape((directory / clip["audio"]).resolve().as_uri())
        text = clip["text"].partition("「")[2].removesuffix("」")
        rows.append(f'<tr><td>{use}</td><td lang="ja">{escape(text)}<br><small>{escape(clip["asr"])}</small></td>'
                    f'<td>{clip["script"]}<br><small>{clip["bank"]} · {clip["id"]} · {clip["seconds"]:.3f}s</small></td>'
                    f'<td><audio preload="none" controls src="{src}"></audio></td></tr>')
    html = """<!doctype html><html lang="zh-CN"><meta charset="UTF-8"><title>相馬透 · 剧情短句</title>
<style>body{font:16px/1.6 sans-serif;margin:32px;color:#213134}table{border-collapse:collapse}
th,td{text-align:left;padding:10px 20px;border-bottom:1px solid #d5dad4}small{color:#536b72}</style>
<h1>相馬透 · 剧情短句</h1><table><thead><tr><th>用途</th><th>原句与本机转写</th><th>PS2 来源</th>
<th>试听</th></tr></thead><tbody>""" + "\n".join(rows) + "</tbody></table></html>"
    (WORK / "listen.html").write_text(html, encoding="utf-8", newline="\r\n")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--install", action="store_true")
    parser.add_argument("--disc", type=Path, default=DISC)
    args = parser.parse_args()
    with Disc(args.disc) as disc:
        clips, audio = collect(disc)
    destination = STORY if args.install else WORK / "preview"
    destination.mkdir(parents=True, exist_ok=True)
    for filename, data in audio.items():
        path = destination / filename
        require(not path.exists() or path.read_bytes() == data, f"Existing file differs: {path}")
    for filename, data in audio.items():
        path = destination / filename
        if not path.exists():
            with path.open("xb") as f:
                f.write(data)
    WORK.mkdir(parents=True, exist_ok=True)
    (WORK / "story-voice-index.json").write_bytes(json_bytes(dict(disc="SLPM-65904", clips=clips)))
    listening_index(clips, destination)
    print(f"Verified {len(clips)} clips in {destination}")


if __name__ == "__main__":
    main()
