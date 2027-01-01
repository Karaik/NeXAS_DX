"""Adapt the local SLPM-65904 disc to the v3 converter's PC input structures."""
from collections import defaultdict
from pathlib import Path
from types import SimpleNamespace
import json
import struct
import subprocess

from prepare import DISC, Disc, ROOT, require
from pilots.leviathan.sprites import full_resolution
from pilots.trio.codecs import disc_sounds
from pilots.trio.media import afs_members
from pilots.trio.sprites import basic_animations, decode_sheet, full_sheet, parse_sprite


def save(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open("x", encoding="utf-8", newline="\n") as out:
        json.dump(data, out, ensure_ascii=False, separators=(",", ":"))


def voice_input(disc, voices, name, table, work):
    """Use the disc's own aliases so the v3 script can assign the right situational and FC cues."""
    folder = work / "bfe_voice"
    folder.mkdir(exist_ok=True)
    (folder / (name.lower() + ".dat")).write_bytes(table)
    for (row,) in struct.iter_unpack("32s", table):
        if not row[0]:
            continue
        alias = Path(row.partition(b"\0")[0].decode("cp932")).stem
        member = voices[alias.upper()][0]
        require(member.name.upper() == alias.upper() + ".ADX", f"Missing voice {alias}")
        dest = folder / (alias + ".wav")
        require(dest.parent == folder and not dest.exists(), "Duplicate voice")
        subprocess.run(["ffmpeg", "-v", "error", "-nostdin", "-f", "adx", "-i", "pipe:0",
                        "-map_metadata", "-1", "-bitexact", dest], input=disc.read(member), check=True)


def extract(work):
    import bfe_waz

    with Disc(DISC) as disc:
        members = defaultdict(list)
        for member in disc.allpac():
            members[member.name].append(member)
        members = full_resolution(disc, members)

        def one(name):
            item, = members[name]
            return disc.read(item)

        save(work / "bfe_waz/Tama_named.json", bfe_waz.named(one("TAMA.DAT")))
        voices = afs_members(disc, [SimpleNamespace(speaker=s) for s in ("Genha", "Renn")])
        # Both bosses have the same drawings. Their PS2 move lists differ by 糸 and 永遠の世界.
        reika = parse_sprite("LEVIATHAN", one("LEVIATHAN.SPR"), one("LEVIATHAN.MZX"))
        for name in ("TOORU", "GENHA", "LEVIATHAN2", "EFFECT"):
            sprite = parse_sprite(name, one(name + ".SPR"), one(name + ".MZX"))
            if name == "LEVIATHAN2":
                require(sprite == reika, "Boss atlases, hitboxes or animation patterns differ")
            save(work / "bfe_spr" / (name.lower() + ".json"), sprite)
            folder = work / ("bfe_effect" if name == "EFFECT" else "bfe_png")
            folder.mkdir(exist_ok=True)
            for image in sprite["images"]:
                sheet = decode_sheet(full_sheet(disc, members[image.upper() + ".GRP"])[1])
                sheet.save(folder / (image + ".png"), compress_level=2)
            if name == "EFFECT":
                continue
            save(work / "bfe_waz" / (name + "_named.json"), bfe_waz.named(one(name + ".WAZ")))
            (work / "bfe_dat").mkdir(exist_ok=True)
            (work / "bfe_dat" / (name + ".cpu")).write_bytes(one(name + ".CPU"))
            if name != "TOORU":
                voice_input(disc, voices, name, one(name + ".DAT"), work)

        # Only the sound duration is used by the conversion. The final game reuses its registered SE files.
        timing = {name: len(blocks) * 28 * 60 / (16 * rate) for name, (rate, blocks) in disc_sounds(disc).items()}
        save(work / "timing.json", timing)
        motions = basic_animations() + [dict(animReverseDirection=0)]
        save(work / "nexas_rt/json/spm/kou.spm.json", dict(animData=motions))
        info = ROOT / "src/main/resources/game/bfe/ps2/dat/EquipmentInfo.DAT"
        dest = work / "bfe_extracted/Update/EquipmentInfo.DAT"
        dest.parent.mkdir(parents=True)
        dest.write_bytes(info.read_bytes())
