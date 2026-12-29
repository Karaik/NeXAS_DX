"""Convert the three SLPM-65904 CPU arsenals against an existing Tooru + BHE build.

Run after generating the merged sprites with Python -B. The read-only BsdxModKit
checkout supplies its BFE decoders, converter modules and PortTool Java harness.
Shared files keep their complete original bytes and receive new action tails.
"""
import argparse
from collections import deque
from copy import deepcopy
from pathlib import Path
import re
import struct
import sys
from unittest.mock import patch

from prepare import DISC, Disc, digest, json_bytes, require
from pilots.trio.catalog import EQUIPMENT, ROSTER, catalog
from pilots.trio.codecs import (Codecs, DEST, KIT, SPRITES, WORK, baseline, disc_sounds,
                             read_json, sources, sound_ogg)
from pilots.trio.tuning import (compress_event, configure_tama, damage_list, hits,
                                 player_move, timing_limits, tune_direct, tune_emitters, tune_projectile)

sys.path.insert(0, str(KIT))
import bfe_waz
import bfe2bsdx_effmap
from bfe2bsdx_basic import double_armor
from bfe2bsdx_common import (BULLET_FILE, EFFECT_FILE, LASER_FILE, SHARED_WAZ, Report,
                             glist, walk)
from bfe2bsdx_tama import Fx
from bfe2bsdx_waz import Converter, Lib, SeMap, effect_target, set_effect_target


EFFECT_SPM = 155
SE_CATEGORY = 37


def objects(skill, slot):
    for phase in skill["phasesInfo"]:
        for unit in phase["skillUnitCollection"]:
            if unit["unitQuantity"] == slot:
                yield from unit["skillInfoObjectList"]


def references(skill):
    for obj in walk(skill):
        if "wazFileNo" in obj and "wazSequenceNo" in obj:
            yield obj["wazFileNo"], obj["wazSequenceNo"]


def check_patterns(skill, spm, slot):
    for ph in skill["phasesInfo"]:
        units = {u["unitQuantity"]: u["skillInfoObjectList"] for u in ph["skillUnitCollection"]}
        require(71 in units and 53 not in units, skill["skillNameJapanese"])
        windows = []
        for obj in units.get(0, []):
            anim, pattern = obj["actionGroupNumber"], obj["actionNumber"]
            require(obj["spmFileSequence"] == slot and 0 <= anim < len(spm["animData"]), str(obj))
            entry = spm["animData"][anim]
            require(0 <= pattern < entry["numPat"], str(obj))
            page = entry["patData"][pattern]["pageNo"][0]
            if all(spm["pageData"][page + d]["hitFlag"] & 1 for d in range(8 if slot == -1 else 1)):
                windows.append((obj["startFrame"], obj["endFrame"]))
        for hit in units.get(41, []):
            if not damage_list(hit)[0] or (not units.get(0) and "ライン親" in skill["skillNameJapanese"]):
                continue
            require(any(a <= hit["endFrame"] and b >= hit["startFrame"] for a, b in windows),
                    f"No attack box at {skill['skillNameJapanese']} {hit['startFrame']}")
        for event in units[71]:
            target = event["bsdxInfoCollectionList2"][0]
            if target["typeList"] == [0, 1]:
                require(0 <= target["paramList"][0] < skill["phaseQuantity"], str(event))
        for items in units.values():
            for obj in items:
                require(0 <= obj["startFrame"] <= obj["endFrame"], str(obj))


def check_sounds(skill, counts):
    for obj in walk(skill):
        if obj.get("typeId") == 23 and obj.get("byteDataList"):
            for data in obj["byteDataList"]:
                group, number = struct.unpack_from("<ii", bytes(v & 255 for v in data))
                require(0 <= group < len(counts) and 0 <= number < counts[group], f"SE {group}/{number}")


def spr(source):
    return read_json(SPRITES / source / (source.lower() + ".spr.json"))


class Sounds(SeMap):
    def __init__(self, base, se_group, bank, *overlays):
        items = glist(se_group)[SE_CATEGORY]["seItems"]
        super().__init__(bfe_waz.FIELDS["enums"]["se"]["names"], SE_CATEGORY, len(items))
        self.bank = bank
        self.existing = {}
        for i, item in enumerate(items):
            name = item.get("seFileName", "")
            if name.upper().startswith("BFE_"):
                require(any((layer / (name + ".ogg")).is_file() for layer in (base, *overlays)), name)
                self.existing[name[4:].lower()] = i

    def get(self, idx):
        name = self.name(idx)
        if name and name.lower() in self.existing:
            return self.cat, self.existing[name.lower()]
        return super().get(idx)

    def frames(self, idx):
        sound = self.bank.get((self.name(idx) or "").lower())
        if sound:
            rate, blocks = sound
            return len(blocks) * 28 * 60 / (16 * rate)

    def render(self, files, prefix="BFE3_", work=WORK):
        rows = []
        for name, index in self.items.items():
            path = prefix + name + ".ogg"
            files[path] = sound_ogg(self.bank[name.lower()], work)
            rows.append(dict(category=self.cat, index=index, name=name, file=path))
        return rows


def effects(shared):
    """Derive effect type -> original pattern and child effects from Tooru's DX tail."""
    skills = shared[EFFECT_FILE]["skillList"]
    markers = {i: int(match[1]) for i, skill in enumerate(skills)
               if (match := re.fullmatch(r"BFEエフェクト(\d+)（透移植）", skill["skillNameJapanese"]))}
    require(len(markers) >= 16, "Expected the existing Tooru BFE effect registry")
    result = {}
    for i, number in markers.items():
        anim, = {o["actionGroupNumber"] for o in objects(skills[i], 0)}
        children = [markers[t[1]] for obj in objects(skills[i], 48)
                    if (t := effect_target(obj)) and t[0] == EFFECT_FILE]
        result[number] = dict(anims=[anim], spawns=children)
    return result


class Projectiles(Fx):
    def chain_has_laser(self, ti, seen=None):
        # The mine is a moving, delayed explosive. Only its tether is a wire.
        return ti != 250 and super().chain_has_laser(ti, seen)

    def line_chain(self, name, ti, proj, mech_tip=None, life=None):
        if ti == 56:
            proj = self.wire
        return super().line_chain(name, ti, proj, mech_tip, life)


class PlayerConverter(Converter):
    def ev_timing(self, event, phase):
        length, patterns = super().ev_timing(event, phase)
        if id(event) in self.limits:
            return compress_event(length, patterns, self.limits[id(event)])
        return length, patterns


def strip_voice(skill):
    for phase in skill["phasesInfo"]:
        phase["skillUnitCollection"] = [u for u in phase["skillUnitCollection"] if u["unitQuantity"] != 53]
    return skill


def kou_skill(dx, index):
    equipment = dx["Kou.mek"]["mekWeaponInfoMap"][str(index)]
    pos = equipment["wazSequence"] + (2 if equipment["upgradeExp"] else 0)
    return dx["Kou.waz"]["skillList"][pos]


def source_files(disc_dir):
    with Disc(disc_dir) as disc:
        members = {m.name: m for m in disc.allpac()}
        skills = {name: bfe_waz.named(disc.read(members[name + ".WAZ"])) for name in EQUIPMENT}
        tama = bfe_waz.named(disc.read(members["TAMA.DAT"]))
        bank = disc_sounds(disc)
    # BFE emits a wire root from the mine, so let its line chain builder handle
    # the root. The generic converter treats an explicit type 2 here as a segment.
    mine_wire = tama[250]["phases"][2]["fire"]
    require((mine_wire["tama"], mine_wire["fire_type"]) == (56, 2), "Wire mine format")
    mine_wire["fire_type"] = 0
    configure_tama(tama)
    return skills, tama, bank


class Actions:
    roster = ROSTER
    catalog = staticmethod(catalog)
    sprites = SPRITES
    projectiles = Projectiles
    # The PS2 bonus disc uses its own effect bank and projectile numbers.
    effect_id = EFFECT_SPM
    effect_sprites = SPRITES / "EFFECT"
    effect_file = "TrioEft.spm.json"
    label = "ＢＦ三機"

    def __init__(self, dx, base, disc):
        require(not any((base / (name.title() + ".waz")).exists() for name in ROSTER),
                "Use --assets with a Tooru build that does not already contain the trio")
        self.skills, tama, bank = source_files(disc)
        self.prepare(dx, tama, Sounds(base, dx["SeGroup.grp"], bank))

    def prepare(self, dx, tama, sounds):
        self.dx = dx
        self.report = Report()
        self.sounds = sounds
        self.shared = {i: dx[name + ".waz"] for i, name in enumerate(SHARED_WAZ)}
        group = glist(dx["WazaGroup.grp"])
        for i, name in enumerate(SHARED_WAZ):
            require(group[i]["wazaDisplayName"] == name and
                    group[i]["param"] == len(self.shared[i]["skillList"]), f"{name} registry")
        self.lib = Lib(dx["Kou.waz"], dx["Term.grp"]["termList"], extra=list(self.shared.values()))
        with patch.object(bfe2bsdx_effmap, "load", return_value=effects(self.shared)):
            self.fx = self.projectiles(self.lib, read_json(self.effect_sprites / "effect.spr.json"), tama, self.sounds, self.report,
                                       self.shared, SHARED_WAZ, self.effect_id, BULLET_FILE, EFFECT_FILE,
                                       LASER_FILE, dx["Kou.waz"], label=self.label)
        self.fx.wire = next(o for o in objects(kou_skill(dx, 38), 48)
                            if (effect_target(o) or (-1,))[0] == LASER_FILE)
        self.default_hit = next(objects(kou_skill(dx, 0), 41))
        self.fallback = next(o for o in objects(kou_skill(dx, 60), 48)
                             if (effect_target(o) or (0,))[0] != 0)
        self.converters = {}

    def anim_base(self, mech, source):
        return 60 if source == mech else 256

    def converter(self, mech, source):
        if source not in self.converters:
            anims = read_json(self.sprites / source / (source.lower() + ".spr.json"))["anims"]
            conv = PlayerConverter(self.lib, anims, self.sounds, self.report, list(map(len, anims)),
                                   fx=self.fx, anim_base=self.anim_base(mech, source))
            conv.default_hit = self.default_hit
            self.converters[source] = conv
        return self.converters[source]

    def convert(self, mech, item):
        skill = player_move(self.skills[item["source"]][item["sourceIndex"]], item)
        conv = self.converter(mech, item["source"])
        conv.limits = timing_limits(skill, item)
        result = conv.convert(skill, kou_skill(self.dx, item["template"]), item["name"],
                              item["code"], fc=item["fc"], fallback_proj=self.fallback)
        tune_direct(result, item)
        tune_emitters(result, item)
        return strip_voice(result)

    def mech(self, name):
        entry = self.catalog(name, self.skills)
        tooru = self.dx["Tooru.waz"]["skillList"]
        skills = [strip_voice(deepcopy(s)) for s in tooru[:12]]
        for item in entry["weapons"]:
            require(item["skill"] == len(skills), item["name"])
            skills.append(self.convert(name, item))
        double_armor(enumerate(skills[12:], 12), self.report, name)
        initializer = strip_voice(deepcopy(tooru[-1]))
        require(initializer["skillNameJapanese"] == "イニシャライザ", "Expected Tooru initializer")
        for sprite in objects(initializer, 0):
            sprite.update(actionGroupNumber=60 + 26, actionNumber=0)
        skills.append(initializer)
        return entry, dict(fileName=name.title(), extensionName="waz", skillList=skills)

    def build(self):
        manifest, files = dict(characters={}, shared=[]), {}
        for name in self.roster:
            entry, main = self.mech(name)
            files[entry["file"]] = main
            manifest["characters"][name.lower()] = entry
        self.fx.hitlock_exempt()
        self.tune_projectiles(manifest, files)
        for group, additions in sorted(self.fx.appended.items()):
            if not additions:
                continue
            require(group in (EFFECT_FILE, BULLET_FILE, LASER_FILE), f"Unexpected WAZ group {group}")
            name = SHARED_WAZ[group] + ".waz"
            shared = self.shared[group]
            double_armor(enumerate(additions, len(shared["skillList"])), self.report, name)
            shared["skillList"].extend(additions)
            files[name] = shared
            manifest["shared"].append(name)
            print(f"{name} +{len(additions)}")
        self.verify(manifest, files)
        return manifest, files

    def tune_projectiles(self, manifest, files):
        for index, (group, seq) in self.fx.tcache.items():
            action = self.fx.appended[group][seq - len(self.shared[group]["skillList"])]
            tune_projectile(action, index)
        self.split_ring_carrier(files["Bachelor.waz"], manifest["characters"]["bachelor"])

    def split_ring_carrier(self, model, entry):
        """One short-lived carrier for the ring. Do not edit the single-bit weapon."""
        group, source = self.fx.tcache[321]
        start = len(self.shared[group]["skillList"])
        additions = self.fx.appended[group]
        ring = deepcopy(additions[source - start])
        target = (group, start + len(additions))
        ring.update(skillNameJapanese="リングビット：コンタクトボム（ＢＦ三機）",
                    skillNameEnglish="BFE_RING321")
        # R3 fired from the carrier at ages 62, 92, 122, ... . The ring's
        # four carriers now have two drop windows each. Child 37 is unchanged.
        timers = 0
        for event in objects(ring, 71):
            test = event["bsdxInfoCollectionList1"][0]
            if test["typeList"] == [2, 0, 1, 3]:
                require(test["paramList"] == [220], "Contact bit lifetime")
                test["paramList"] = [106]
                timers += 1
        require(timers == 3, "Ring bit must expire in each movement state")
        additions.append(ring)
        weapon, = [w for w in entry["weapons"] if w["name"] == "リングビット：コンタクトボム"]
        spawns = [e for e in objects(model["skillList"][weapon["skill"]], 48)
                  if effect_target(e) == (group, source)]
        require(len(spawns) == 4, "Expected four ring carriers")
        for event in spawns:
            set_effect_target(event, target)
        self.report.add("RING", f"Tama04[{source}] single -> [{target[1]}] ring only, 106F lifetime")

    def utility(self, item, action):
        return item["name"] == "シールド"

    def verify(self, manifest, models):
        """Check the complete newly generated graph, never editing inherited actions."""
        require(not self.report.items["DROPPED"], "Unresolved laser chain")
        effect_spm = read_json(self.effect_sprites / self.effect_file)
        counts = [len(g.get("seItems") or []) for g in glist(self.dx["SeGroup.grp"])]
        counts[SE_CATEGORY] += len(self.sounds.items)
        additions = {}
        for group, skills in self.fx.appended.items():
            start = len(self.shared[group]["skillList"]) - len(skills)
            for i, action in enumerate(skills, start):
                check_patterns(action, effect_spm, self.effect_id)
                check_sounds(action, counts)
                additions[group, i] = action
        used = set()
        for name, entry in manifest["characters"].items():
            model = models[entry["file"]]
            spm = read_json(self.sprites / name.upper() / (model["fileName"] + ".spm.json"))
            for skill in model["skillList"]:
                check_patterns(skill, spm, -1)
                check_sounds(skill, counts)
            for item in entry["weapons"]:
                action = model["skillList"][item["skill"]]
                queue, seen, first_power = deque([action]), set(), 0
                while queue:
                    skill = queue.popleft()
                    if not first_power:
                        first_power = next((p for h in hits(skill) if (p := damage_list(h)[0])), 0)
                    for target in references(skill):
                        if target in seen:
                            continue
                        group, seq = target
                        require(group in self.shared and 0 <= seq < len(self.shared[group]["skillList"]),
                                f"{item['name']} references {group}/{seq}")
                        if target in additions:
                            seen.add(target)
                            queue.append(additions[target])
                item["power"] = first_power * 3 // 2
                require(first_power > 0 or self.utility(item, action), item["name"])
                used.update(seen)
        require(used == set(additions), f"Detached actions {set(additions) - used}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--disc", type=Path, default=DISC)
    parser.add_argument("--assets", type=Path)
    parser.add_argument("--preview", action="store_true", help="keep all results in target")
    args = parser.parse_args()
    base = args.assets or baseline()
    codec = Codecs()
    actions = Actions(codec.decode(sources(base)), base, args.disc)
    manifest, models = actions.build()
    (WORK / "report.txt").write_text(actions.report.dump(), encoding="utf-8", newline="\r\n")
    files = codec.encode(models)
    manifest["se"] = actions.sounds.render(files)
    print("New sounds", manifest["se"])
    for name in manifest["shared"]:
        old = (base / name).read_bytes()
        require(files[name].startswith(old), f"Existing actions changed in {name}")
    files["actions.json"] = json_bytes(manifest)
    target = WORK if args.preview else DEST
    target.mkdir(parents=True, exist_ok=True)
    for name, content in files.items():
        (target / name).write_bytes(content)
        print(name, len(content), digest(content))


if __name__ == "__main__":
    main()
