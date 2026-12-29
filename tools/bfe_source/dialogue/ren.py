"""Extract four full Renn lines from SLPM-65904. Check by default, --publish adds missing files."""
import argparse
from pathlib import Path
import re

from prepare import DISC, MEDIA, Disc, digest, json_bytes, publish, require
from dialogue.voices import archive_index, decode_lv, ffmpeg, script_index


OUTPUT = MEDIA / "leviathan/media/Leviathan2"
# Original cue, script, one-based voiced line, exact dialogue, VOICE2 member.
# No manual trimming or mixing. The two confirmation takes remain independent.
PICKS = (
    ("108472", "REN03.BIN", 54, "うんっ！", 6430),
    ("109682", "REN37.BIN", 181, "うん……！", 9054),
    ("109196", "REN27.BIN", 34, "待って……！", 7934),
    ("108491", "REN05.BIN", 19, "あっ………！", 6481),
)


def collect(disc):
    rows = script_index(disc)
    anchor = rows["108230"]
    require(anchor["script"] == "REN01A.BIN" and anchor["speaker"] == 6
            and "@r水坂 憐@みずさか れん@" in anchor["text"], "Missing Renn name anchor")
    scripts = {entry.index: entry for entry in disc.allpac() if entry.name.endswith(".BIN")}
    members = archive_index(disc)
    clips, files = [], {}
    for code, script, line, dialogue, index in PICKS:
        row = rows[code]
        require(row["speaker"] == anchor["speaker"] and row["script"] == script
                and row["text"].startswith("@v" + code) and row["text"].endswith("「" + dialogue + "」"),
                f"Unexpected Renn cue {code}")
        source = scripts[row["scriptIndex"]]
        binary = disc.read(source)
        # Count all @v markers in this BIN, including cues reused elsewhere.
        markers = list(re.finditer(rb"@v[0-9A-Za-z]{6}", binary))
        require(source.name == script and len(markers) >= line and markers[line - 1].start() == row["textOffset"],
                f"Moved Renn line {code}")
        bank, member = members[code]
        require(bank == "VOICE2" and member.index == index, f"Unexpected voice archive entry {code}")
        raw = disc.read(member)
        pcm = decode_lv(raw)
        ogg = ffmpeg(pcm, "-f", "s16le", "-ar", "24000", "-ac", "1", "-i", "pipe:0",
                     "-map_metadata", "-1", "-c:a", "libvorbis", "-q:a", "5", "-bitexact", "-f", "ogg")
        restored = ffmpeg(ogg, "-f", "ogg", "-i", "pipe:0", "-f", "s16le")
        require(any(restored) and abs(len(restored) - len(pcm)) <= 2048, f"Invalid Renn OGG {code}")
        audio = f"RennStory{code}.ogg"
        files[audio] = ogg
        clips.append(dict(id=code, **row, line=line, dialogue=dialogue, bank=bank, index=index,
                          offset=member.offset, size=member.size, lvSha=digest(raw),
                          samples=len(pcm) // 2, seconds=round(len(pcm) / 48000, 3),
                          audio=audio, oggSha=digest(ogg)))
    files["renn-story.json"] = json_bytes(dict(role="Leviathan2", speaker=6, disc="SLPM-65904",
                                               anchor=dict(id="108230", **anchor), clips=clips))
    return files


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--disc", type=Path, default=DISC)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--publish", action="store_true")
    mode.add_argument("--check", action="store_true", help="Compare without writing (default)")
    args = parser.parse_args()
    with Disc(args.disc) as disc:
        files = collect(disc)
    missing = publish(OUTPUT, files, check=not args.publish)
    print(f"{missing} {'created' if args.publish else 'missing'} under {OUTPUT}")
    return int(bool(missing) and not args.publish)


if __name__ == "__main__":
    raise SystemExit(main())
