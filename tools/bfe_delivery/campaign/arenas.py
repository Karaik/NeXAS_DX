"""Verify the effective layered BHE arenas and the compatibility overlays."""
from contextlib import ExitStack
from hashlib import sha256

from campaign.binary import uint
from campaign.maps import MAP_GROUP, map_resources, map_rows, radar_hashes, sprite_images
from campaign.gates import GATES, verify_gate_pack
from pac import Archive, require
from prepare_named import checked
import named
import publish as base


def se_group_count(patch):
    """Use the highest mounted SeGroup, including disabled rows in its declared count."""
    with ExitStack() as stack:
        source = patch
        for name in reversed(tuple(named.RENAMES.values())):
            if "segroup.grp" in source.members:
                break
            source = Archive(checked(base.RELEASE / "game" / name), stack)
        require("segroup.grp" in source.members, "Missing mounted SeGroup.grp")
        data = source.read("segroup.grp")
        count = uint(data, 0)
        require(0 < count <= (len(data) - 4) // 4, "Invalid SeGroup.grp count")
        return count


def arena_media(patch, resources=None, *, require_radars=False):
    """Derive permitted 05 additions from the immutable map and SPM files in 01."""
    # Old receipts have no radar layer. Every new roster must include all
    # selectable arenas. Validate only these maps, never unrelated SPMs.
    radars = require_radars or any(k.startswith("r_bhe_") and k.endswith(".spm") for k in patch.members)
    maps, sprites, slots, hashes = [], {}, {}, {}
    images = set()
    gates = verify_gate_pack(patch)
    with ExitStack() as stack:
        first, *later = [Archive(checked(base.RELEASE / "game" / name), stack) for name in named.RENAMES.values()]
        mounted = set().union(*(pack.members.keys() for pack in (first, *later)))
        for index, resource, occupied, _ in map_rows(patch.read(MAP_GROUP)):
            # The named BHE import uses 372..507 for arenas. 508 is the black backdrop.
            gate = gates and index in GATES
            if index not in range(372, 508) or (occupied and not gate) or not resource.startswith("bhe_"):
                continue
            key = resource + ".map"
            require(key in first.members, f"Missing original arena: {key}")
            fg, sprite, fixed, expected = map_resources(first.read(key), first, lotus=gate and index == 507)
            if (fg and fg not in first.members) or (sprite and sprite not in first.members):
                require(not gate, f"Missing required Hell Gate arena media: {key}")
                continue
            maps.append(index)
            if radars:
                hashes.update(radar_hashes(patch, resource))
            if sprite and sprite not in sprites:
                # A shared image needs just one owner in the receipt. Keep the first map in table order.
                sprites[sprite] = sorted(sprite_images(first.read(sprite)) - mounted - images)
                images.update(sprites[sprite])
            if fixed:
                require(key in patch.members and patch.members[key][0] == first.members[key][0]
                        and patch.read(key) == expected, f"Unexpected scrolling background change: {key}")
                slots[key] = fixed
                hashes[key] = sha256(expected).hexdigest()
    require(images <= patch.members.keys(), f"Missing BHE images: {sorted(images - patch.members.keys())[:8]}")
    if resources is not None:
        require(resources.is_dir() and resources == resources.resolve(), f"Invalid BHE resources: {resources}")
        sources = {}
        for file in resources.iterdir():
            key = file.name.casefold()
            if key in images:
                require(key not in sources and file.is_file() and base.bounded(file, resources) == file,
                        f"Ambiguous or redirected BHE image: {key}")
                sources[key] = file
        require(images == sources.keys(), f"Missing source BHE images: {sorted(images - sources.keys())[:8]}")
    for key in sorted(images):
        _, _, plain, stored = patch.members[key]
        require(plain == stored, f"Map PNG must be stored uncompressed in the PAC: {key}")
        data = patch.read(key)
        if resources is not None:
            require(data == sources[key].read_bytes(), f"Changed BHE source image: {key}")
        hashes[key] = sha256(data).hexdigest()
    result = dict(maps=maps, scrollSlots=slots, sprites=sprites)
    if radars:
        result["radarCount"] = len(maps)
    return result, hashes
