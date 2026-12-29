"""Rebuild Quwon, Ayane and Tukina's menu pictures, HUD and battle audio from SLPM-65904.

Run run.py second sprites first. The default checks the existing set. Use --publish to
add missing files after checking all existing files for conflicts.
"""
from prepare import MEDIA, ROOT, cstring, require
from pilots.trio import media as trio_media
from pilots.trio.media import Role


OUTPUT = MEDIA / "second/media"
SPRITES = MEDIA / "second/sprites"
WORK = ROOT / "target/bfe-second-tmp/media"

ROLES = (
    Role("Quwon", (2881, "KUWO1A1", 288, -274, -465, 1.65),
         (2989, "STANDMEKA_QUWON01A", 245, -591, -452, 1.91), (155, 46, 80), 68,
         (("QUWON.DAT", 16, None),), 213),
    Role("Ayane", (979, "AYAN2A2", 293, -205, -449, 1.58),
         (2948, "STANDMEKA_AYANEARMY01A", 245, -578, -449, 1.92), (145, 68, 87), 8,
         (("AYANE.DAT", 15, None), ("AYANE_BOSS.DAT", 1, None)), 41),
    Role("Tukina", (449, "TUKI1C2", 288, -215, -447, 1.63),
         (2958, "STANDMEKA_TUKINA01A", 240, -343, -448, 1.94), (134, 67, 87), 46,
         (("TUKINA.DAT", 20, "TUKINA_A.DAT"), ("TUKINA_B.DAT", 10, "TUKINA_BOSS.DAT")), 295),
)


def voices(role, read, disc, members):
    def distinct_rows(bank):
        data = read(bank)
        if bank != "AYANE_BOSS.DAT":
            return data
        # The BOSS bank reuses all fourteen other calls, in the same slots.
        original = read("AYANE.DAT")
        # Slot 9 is empty but contains stale bytes after its leading NUL.
        require(len(data) == len(original) == 12 * 4 * 32, "Unexpected Ayane bank length")
        changes = {}
        for i in range(0, len(data), 32):
            old, new = cstring(original[i:i + 32]), cstring(data[i:i + 32])
            if old != new:
                changes[i // 32] = (old, new)
        require(changes == {28: ("Ayane0901.wav", "Ayane0911.wav")}, "Unexpected AYANE_BOSS.DAT overrides")
        start, end = 28 * 32, 29 * 32
        return bytes(start) + data[start:end] + bytes(len(data) - end)

    return trio_media.voices(role, distinct_rows, disc, members)


def gather(disc, model):
    return trio_media.gather(disc, model, roles=ROLES, sprites=SPRITES, voice_reader=voices)


if __name__ == "__main__":
    raise SystemExit(trio_media.main(__doc__, OUTPUT, gather))
