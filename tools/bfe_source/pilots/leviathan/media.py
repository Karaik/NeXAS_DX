"""Rebuild the two Leviathans' menu pictures, HUD and voice banks from SLPM-65904.

Run run.py leviathan sprites first. --check is the default. --publish only adds
missing files after verifying every existing file against the original sources.
"""
from pilots.trio import media as trio_media
from prepare import MEDIA, ROOT, require
from pilots.trio.media import Role, sprite_pose


OUTPUT = MEDIA / "leviathan/media"
SPRITES = MEDIA / "leviathan/sprites"
WORK = ROOT / "target/bfe-second-tmp/leviathan-media"

# Both bosses use the same seven sheets. Reika faces forward with the core
# exposed. Renn opens the outer rings in her exclusive 永遠の世界 animation.
# The two DAT tables identify the pilots by the Reika and Renn alias prefixes.
# Preserve both recordings per alias, including the identically named 0901 ADXs.
ROLES = (
    Role("Leviathan", (2673, "REIK1B1", 304, -296, -449, 1.53),
         (16, "LEVIATHAN000.GRP", 288, 296, 1.56), (189, 67, 82), 73,
         (("LEVIATHAN.DAT", 15, None),), 245, "Reika", (1, 16)),
    Role("Leviathan2", (1922, "RENN1B2", 306, -148, -446, 1.50),
         (280, "LEVIATHAN006.GRP", 400, 360, 1.25), (93, 73, 82), 74,
         (("LEVIATHAN2.DAT", 10, None),), 275, "Renn", (272, 280)),
)


def art(role, read, weights, sprites=SPRITES):
    """Use the unscaled PS2 sheet. The playable SPM is reduced to 3/8 resolution."""
    frame, source, width, height, scale = role.meka
    machine, atlas = sprite_pose(role, sprites, frame)
    require(machine.size == (width, height) and atlas == source, f"Unexpected {role.name} frame {frame}")
    w, h = round(width * scale), round(height * scale)
    rect = [-w // 2, -(465 + h) // 2, w, h]  # Centre the sphere inside the 465-pixel pilot window.
    meka = machine, rect, [role.name.upper() + ".SPR", source]
    images, meta = trio_media.art(role, read, weights, sprites, meka_pose=meka)
    meta.update(mekaFrame=frame, speaker=role.speaker)
    return images, meta


def gather(disc, model):
    return trio_media.gather(disc, model, roles=ROLES, sprites=SPRITES, art_reader=art)


if __name__ == "__main__":
    raise SystemExit(trio_media.main(__doc__, OUTPUT, gather))
