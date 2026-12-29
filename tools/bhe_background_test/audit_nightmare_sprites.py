"""Trace NIGHTMARE enemy attacks to their actual SPM poses in mounted BSDX archives.

python -B tools/bhe_background_test/audit_nightmare_sprites.py [--pac <combined/05ModBfe.pac>]

This optional, read-only diagnostic follows positive HELL_EX and BFE_HELL actions,
including nested effects and skill changes. Missing image names are evidence
for investigation, never a build gate. Runtime-selected poses and map parts
are outside this audit. Legacy installations report IDs without HELL_EX.
"""
import argparse
from contextlib import ExitStack
from functools import cache
import json
from pathlib import Path
import struct
import sys

ROOT = Path(__file__).resolve().parents[2]
GAME = ROOT / 'target/bhe-user-playable/game'
PROJECT = ROOT / 'src/main/resources/stage/nightmare.json'
sys.dont_write_bytecode = True
sys.path.insert(0, str(ROOT / 'tools/bfe_delivery'))
from pac import Archive, ENTRY, decode_directory, require
from campaign.profiles import EVENT

LAYERS = ('Bmp', 'Dat', 'System', 'Face', 'Stand', 'Thumbnail', 'Visual', 'Update',
          'Update2', 'Config', '01ModBhe', '02ModBhe', '03ModBfe')


class StockArchive(Archive):
    """Stock System, Thumbnail and Visual can have a nonzero fourth signature byte."""

    def __init__(self, path, stack):
        self.stream = file = stack.enter_context(path.open('rb'))
        magic, count, mode = struct.unpack('<4sII', file.read(12))
        require(magic[:3] == b'PAC' and mode == 4 and 0 < count <= 100000, f'Invalid PAC {path}')
        end = file.seek(-4, 2)
        size, = struct.unpack('<I', file.read(4))
        require(0 < size <= min(end - 12, 16 << 20), f'Invalid PAC directory {path}')
        file.seek(end - size)
        entries = decode_directory(file.read(size), ENTRY.size * count)
        self.members = {}
        for raw, offset, plain, stored in ENTRY.iter_unpack(entries):
            name = raw.partition(b'\0')[0].decode('cp932')
            require(12 <= offset <= offset + stored <= end - size and plain < 256 << 20,
                    f'Invalid PAC member {path} {name}')
            self.members[name.casefold()] = (name, offset, plain, stored)


class Reader:
    def __init__(self, data):
        self.data, self.pos = data, 0

    def ints(self, n):
        values = struct.unpack_from(f'<{n}i', self.data, self.pos)
        self.pos += n * 4
        return values

    def number(self):
        value, = struct.unpack_from('<i', self.data, self.pos)
        self.pos += 4
        return value

    def count(self):
        value = self.number()
        require(0 <= value <= 100000, f'Invalid count {value} at offset {self.pos - 4}')
        return value

    def text(self):
        end = self.data.index(0, self.pos)
        value = self.data[self.pos:end].decode('cp932', 'replace')
        self.pos = end + 1
        return value

    def collection(self):
        # Shared BsdxInfoCollection in MEK CPU events, WAZ terms and action changes.
        self.pos += 4
        values = [self.ints(self.count()) for _ in range(4)]
        self.pos += 4
        return values


def group(raw, fields, has_count=True):
    r = Reader(raw)
    result = {}
    for key in range(r.count()):
        if r.number():
            names = [r.text() for _ in range(fields)]
            result[key] = (names, r.count() if has_count else None)
    require(r.pos == len(raw), 'Unexpected GRP layout')
    return result


def meka(raw):
    r = Reader(raw)
    basic, _, weapons, ai, voices, _ = r.ints(6)
    r.pos = basic
    for _ in range(5):
        r.text()
    waz, spm = r.ints(2)
    r.pos = weapons
    actions = {}
    for index in range(r.count()):
        if r.number():
            label, _, _ = r.text(), r.text(), r.text()
            actions[index] = (label, r.ints(19)[1])
    require(r.pos == ai, 'Unexpected MEK weapon layout')
    active = set()
    for _ in range(r.count()):
        r.text()
        profile = r.text()
        for _ in range(r.count()):
            r.pos += 2  # CCpuEvent kind
            r.collection()
            event = EVENT.unpack_from(raw, r.pos)
            r.pos += EVENT.size
            if event[0] == 2:
                index = r.number()
                if profile in ('HELL_EX', 'BFE_HELL') and (event[3] > 0 or event[4] > 0):
                    active.add(index)
            else:
                r.pos += 48
    require(r.pos == voices, 'Unexpected MEK AI layout')
    return waz, spm, {k: actions[k] for k in sorted(active)}


# SkillInfoFactory.SKILL_INFO_TYPE_ENTRIES_BSDX maps 72 slots to event types.
# Each event has two frame numbers, then a fixed payload and optional child
# events. Nested IDs follow CEvent*.readInfo in dto/bsdx/waz/wazfactory.
SLOTS = (13, 2, 2, 2, 2, 2, 14, 15, 9, 3, 3, 5, 6, 2, 7, 10, 3, 3, 3, 3, 8, 2, 2, 2,
         0, 0, 0, 0, 0, 0, 0, 0, 0, 12, 0, 0, 0, 0, 0, 0, 0, 16, 16, 0, 35, 17, 18, 0,
         19, 20, 21, 22, 23, 24, 0, 0, 0, 0, 0, 2, 25, 26, 27, 28, 29, 30, 31, 0, 0, 0, 0, 34)
FIXED = (16, 16, 24, 24, 8, 0, 0, 4, 4, 0, 0, 0, 32, 12, 16, 44, 96, 32, 24,
         44, 14, 0, 56, 0, 0, 16, 36, 16, 40, 48, 24, 2, 0, 54, 0, 112)
TERMS = {5: 1, 6: 1, 7: 2, 9: 1, 10: 1, 11: 1, 14: 1, 25: 1, 30: 1, 32: 1}
T = 5  # The 0xFFFFFFFF child type also calls CEventTerm.
CHILDREN = {
    8: (T, 3, 2),
    16: (T,) * 6 + (32,) + (T,) * 9 + (4, 33, 33, 33, 33, T, T, T, T, 2, T, 25, 23, T, T, T, 35),
    17: (9, 9), 18: (9,),
    19: (T, T, T, 4, 2, 2, 2, 5, 9, 3, 3, 3, T, 0, 2, 23, 2, 2, 2, 2, 14, 15, 9,
         3, 3, 5, 2, 7, 9, 3, 3, 3, 3, 2, 2, 2, 0, 0, 0, 0, 2, T, T, T, T),
    21: (0, 0), 27: (9,), 28: (9,), 29: (5,), 31: (5, 9, 0, 0, T),
    33: (T,) * 8 + (9, 11, T, T, 11, T, T, T, T), 35: (T,) * 24 + (4,),
}


def read_waz(raw, count):
    r = Reader(raw)
    skills = []

    def event(kind):
        start, end = r.ints(2)
        if kind == 13:  # CEventSprite
            sprites.append((*r.ints(3), phase, start, end))
        elif kind == 4:  # CEventWazaSelect
            links.append(r.ints(2))
        elif kind == 34:  # CEventChange modes 1 and 2 change skills, 0 and 3 change phases.
            for _ in range(r.count()):
                r.collection()
            modes, params, _, _ = r.collection()
            if modes and modes[0] in (1, 2) and len(params) >= 2:
                links.append(params[:2])
            r.pos += 4
        elif kind in (23, 24):  # Variable sound and voice lists.
            if kind == 24:
                r.pos += 12
            size = r.count()
            r.pos += size * (16 if kind == 23 else 12)
        else:
            for _ in range(TERMS.get(kind, 0)):
                r.collection()
            r.pos += FIXED[kind]
            for child in CHILDREN.get(kind, ()):
                if r.number():
                    event(child)

    for _ in range(count):
        sprites, links = [], []
        skills.append((sprites, links))
        if not r.number():
            continue
        r.text()
        r.text()
        for phase in range(r.count()):
            for kind in SLOTS:
                for _ in range(r.count()):
                    event(kind)
                unknown = r.count()
                r.pos += unknown * 20
        suffixes = r.count()
        r.pos += suffixes * 8
    require(r.pos == len(raw), 'WAZ length disagrees with WazaGroup')
    return skills


def directions(rotation, mirror):
    # Same offset set as SpmAnimationPages / BSDX 7655A0. Integer rounding
    # permits direction 16 for 16-way rotation without mirroring.
    if rotation == 7:
        return 1
    require(0 <= rotation <= 6, f'Invalid rotation {rotation}')
    count = (1, 2, 4, 8, 16, 24, 40)[rotation]
    if mirror == 0:
        return 359 // (360 // count) + 1
    if mirror == 1:
        return 1 if rotation == 1 else count // 2 + 1
    require(mirror != 2 or count >= 4, 'Invalid quarter mirroring')
    return count // 4 + 1 if mirror == 2 else 0


def read_spm(raw):
    r = Reader(raw)
    version = r.text()
    require(version in ('SPM VER-2.00', 'SPM VER-2.02'), f'Unknown SPM version {version}')
    extra = int(version == 'SPM VER-2.02')
    pages = []
    for _ in range(r.count()):
        chips, *header = r.ints(11)
        r.pos += extra + 28 * (header[-1] & 0xFFFFFFFF).bit_count()
        indices = []
        for _ in range(chips):
            indices.append(r.number())
            r.pos += 52 + extra
        pages.append(indices)
    names = [r.text() for _ in range(r.count())]
    tracks = r.count()
    animations = []
    for _ in range(r.count()):
        r.text()
        patterns, rotation, mirror = r.ints(3)
        poses = [r.ints(tracks + 1)[1:] for _ in range(patterns & 0xFFFF)]
        animations.append((directions(rotation, mirror), poses))
    return pages, names, animations


def audit(game, pac, stack):
    mounted = {}
    paths = [game / (layer + '.pac') for layer in LAYERS]
    for path in [*paths, pac]:
        reader = StockArchive if path.stem in ('System', 'Thumbnail', 'Visual') else Archive
        archive = reader(path, stack)
        mounted.update(dict.fromkeys(archive.members, archive))

    def read(name):
        key = name.casefold()
        return mounted[key].read(key)

    meks = group(read('MekaGroup.grp'), 2, False)
    waz = group(read('WazaGroup.grp'), 3)
    spm = group(read('SpriteGroup.grp'), 2)

    @cache
    def skills(key):
        names, count = waz[key]
        return read_waz(read(names[2] + '.waz'), count)

    @cache
    def sprites(key):
        return read_spm(read(spm[key][0][0]))

    @cache
    def missing(key, animation, pose):
        pages, names, animations = sprites(key)
        width, poses = animations[animation]
        hits = {}
        for base in poses[pose]:
            # The native routine adds the direction before filtering negative pages.
            for page in range(max(0, base), base + width):
                for index in pages[page]:
                    require(0 <= index < len(names), f'Invalid image {key}/{page}/{index}')
                    checked.add((key, index))
                    if names[index].casefold() not in mounted:
                        hits.setdefault(index, set()).add(page)
        return [(index, names[index], sorted(pages)) for index, pages in hits.items()]

    stages = json.loads(PROJECT.read_bytes())['stages']
    ids = {enemy['mekaId'] for stage in stages for enemy in stage['opening']}
    ids.update(enemy['mekaId'] for stage in stages for wave in stage['waves'] for enemy in wave['enemies'])
    checked, hits, skipped = set(), [], []
    weapons = nodes = events = dynamic = 0
    for actor in sorted(ids):
        own, sprite, actions = meka(read(meks[actor][0][0] + '.mek'))
        if not actions:
            skipped.append(actor)
        for weapon, (label, action) in actions.items():
            require(action >= 0, f'Invalid action for MEK {actor} weapon {weapon}')
            weapons += 1
            queue, seen = [(own, action)], set()
            while queue:
                group_id, skill = queue.pop()
                if (group_id, skill) in seen:
                    continue
                seen.add((group_id, skill))
                nodes += 1
                poses, links = skills(group_id)[skill]
                queue.extend((own if g < 0 else g, n) for g, n in links if n >= 0)
                for key, animation, pose, phase, start, end in poses:
                    if key == -2 or animation < 0 or pose < 0:
                        dynamic += 1
                        continue
                    key = sprite if key == -1 else key
                    events += 1
                    for index, name, pages in missing(key, animation, pose):
                        hits.append(dict(meka=actor, weapon=weapon, label=label, waz=waz[group_id][0][2],
                                         skill=skill, phase=phase, frames=[start, end], spm=spm[key][0][0],
                                         animation=animation, pose=pose, pages=pages, image=index, file=name))
    return dict(pac=str(pac), profiles=len(ids) - len(skipped), noActiveHellEx=skipped, weapons=weapons,
                wazFiles=skills.cache_info().currsize, skillNodes=nodes, spriteEvents=events,
                dynamicSkipped=dynamic, imageSlots=len(checked), missingEvents=len(hits), hits=hits)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--game', type=Path, default=GAME, help='Installed game with base and 01–03 archives')
    parser.add_argument('--pac', type=Path, help='Override the installed, combined 05ModBfe.pac')
    args = parser.parse_args()
    with ExitStack() as stack:
        print(json.dumps(audit(args.game, args.pac or args.game / '05ModBfe.pac', stack), indent=2))


if __name__ == '__main__':
    main()
