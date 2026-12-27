"""Translate the four bonus players with their own PS2 events, effects and projectiles."""
from copy import deepcopy
import importlib.util
import re
import unicodedata

from neko_sprite import ROSTER
from prepare import Disc, json_bytes, require
from trio_actions import (Actions, Projectiles, Sounds, SE_CATEGORY, bfe_waz, glist, kou_skill,
                          set_effect_target, strip_voice)
from trio_actions_io import Codecs, KIT, disc_sounds, sources
from trio_actions_tuning import apply_direct, damage_list, hits
from neko_roles import description, tune, direct_power, event_limits

# 63 three-level techniques + the visible marker missile + 21 FC. The two
# lower marker copies are not equipment. Slot 85 is the independent initializer.
SKILLS = (*range(2, 189, 3), 191, *range(192, 213))
# In the bonus mode the named variants live in the first of the three level
# records. Do not select the generic Lv3 just because its base power is higher.
VARIANTS = {
    "Shindou": {54, 60, 63, 72, 102},
    "Kiyoka": {72},
    "Hiyori": {27, 51, 60, 63, 69, 72, 75, 180, 183},
    "Fau": {51, 57, 60, 63, 69, 72, 75},
}
# Keep a complete set of short punches, launches, forward attacks and ranged
# answers readily available. The final index is the signature FC.
EQUIPMENT = {
    "Shindou": ("NSD", [0, 1, 2, 18, 20, 21, 24, 8, 3, 34, 36, 39], 206),
    "Kiyoka": ("NKY", [0, 1, 2, 24, 19, 3, 8, 10, 21, 54, 39, 50], 211),
    "Hiyori": ("NHY", [0, 17, 2, 9, 20, 21, 23, 24, 25, 60, 61, 58], 195),
    "Fau": ("NFA", [0, 17, 2, 19, 20, 21, 23, 24, 25, 59, 60, 61], 210),
}
DESCRIPTIONS = {
    "メカ進藤": "小型のメカ進藤を発射する。敵を追いかけ、接触すると周囲を爆発に巻き込む。",
    "サテライトキャノン": "上空の衛星から強力な砲撃を呼び出す。敵を足止めしてから狙おう。",
    "サテライトフィールド": "衛星の力で周囲の敵を引き寄せ、光の奔流に巻き込む。",
    "そよ風の贈り物": "巨大な竜巻を放つ。進路上の敵を引き寄せ、連続でダメージを与える。",
    "ボミングメカひよりん": "小型のひよりんを展開し、敵の頭上から爆弾を落とす。",
    "対空メカひよりん": "小型のひよりんを呼び出す。空中の敵を狙って弾を連射する。",
    "メガ・プーストアッパー": "連続アッパーで敵を打ち上げ、落下と同時に周囲を爆発に巻き込む。",
    "やかマシンガン": "前方に弾を連射する。離れた相手へのけん制や追撃に使える。",
    "ヘッドスライディング": "頭から敵の足元に滑り込み、次の攻撃へつなぐ。",
}


def load_templates():
    # Use the external toolkit's table for corresponding Kou actions only.
    # All actual movements and fire events come from the named PS2 WAZs.
    config = KIT.parent / "mods/phase3b_tooru/mech_config.py"
    spec = importlib.util.spec_from_file_location("tooru_templates", config)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module.TEMPLATE


def title(source):
    return unicodedata.normalize("NFKC", source).replace("■", "").strip()


def cue(skill):
    rows = []
    for phase, info in enumerate(skill["phases"]):
        for event in info["events"]:
            if event["voice_kind"] >= 0 and event["voice_rate"] > 0:
                rows.append(dict(phase=phase, category=event["voice_kind"], choice=event["voice_no"],
                                 rate=event["voice_rate"]))
    return rows


class NekoProjectiles(Projectiles):
    def line_chain(self, name, ti, proj, mech_tip=None, life=None):
        if ti == 449:
            # Kiyoka's orbital cannon uses the same segment 24 and endpoint
            # 91 as a level-three line laser. The FC template points to DX
            # Laser[60], a spark with no tip. Grafting a tip onto that parent
            # can recreate it indefinitely within one frame near a wall.
            # Use the complete DX 39 -> 42 -> 45/46 root/parent chain and
            # keep the native PS2 449 -> 450 -> 451 count and hit events.
            require("レーザー" in self.SH[self.LF]["skillList"][39]["skillNameJapanese"],
                    "Expected the original level-three laser template")
            proj = deepcopy(proj)
            set_effect_target(proj, (self.LF, 39))
        return super().line_chain(name, ti, proj, mech_tip, life)


class NekoActions(Actions):
    projectiles = NekoProjectiles
    roster = tuple(n.upper() for n in ROSTER)
    label = "ねこ"
    effect_id = 165
    effect_file = "NekoEft.spm.json"

    def __init__(self, dx, tooru, eight, sprites, disc):
        self.sprites = sprites
        self.effect_sprites = sprites / "EFFECT"
        self.templates = load_templates()
        with Disc(disc) as image:
            members = {m.name.upper(): m for m in image.allpac()}
            self.skills = {name.upper(): bfe_waz.named(image.read(members[stem + ".WAZ"]))
                           for name, (stem, _, _) in ROSTER.items()}
            tama = bfe_waz.named(image.read(members["NEKO_TAMA.DAT"]))
            require(len(tama) == 512, "Expected the extended PS2 projectile table")
            # The two pull holds branch around phase 10. A linear -1 fallback
            # otherwise selects its spent beam (209/5) with no contact box.
            # Continue the field from 8–9, leaving the two actual bursts intact.
            field = tama[506]["phases"]
            require(field[8]["events"][0]["anim"] == 48, "Unexpected satellite field")
            for phase in (11, 12):
                hold, = field[phase]["events"]
                require(hold["anim"] == -1 and hold["attack_rects"] == 4, "Unknown satellite hold")
                hold["anim"] = 48
            sounds = Sounds(tooru, dx["SeGroup.grp"], disc_sounds(image), eight)
            for i, item in enumerate(glist(dx["SeGroup.grp"])[SE_CATEGORY]["seItems"]):
                name = item.get("seFileName", "")
                if name.upper().startswith(("BFE3_", "BFE4_", "BFE5_")):
                    require((eight / (name + ".ogg")).is_file(), name)
                    sounds.existing[name[5:].lower()] = i
        self.prepare(dx, tama, sounds)

    def catalog(self, mech, sources):
        name = mech.title()
        prefix, loadout, signature = EQUIPMENT[name]
        weapons = []
        for i, base in enumerate(SKILLS):
            row = i if i < 63 else i + 2
            reference = self.dx["Tooru.mek"]["mekWeaponInfoMap"][str(row)]
            index = base - 2 if base - 2 in VARIANTS[name] else base
            skill = sources[mech][index]
            header = skill["header"]
            special = header["group"] == 1
            require(special == (base >= 192) and skill["index"] == index, "PS2 bonus weapon table changed")
            label = title(header["name"]) if index != base or special else reference["weaponName"]
            text = description(label, DESCRIPTIONS.get(label, reference["weaponDescription"]))
            require(text and "レベル" not in text, "Unexpected level reference in " + label)
            heat = tune(name, i, 80 if special else max(3, min(22, (reference["heatMaxConsumption"] + 1) // 2)))
            weapons.append(dict(name=label, description=text, source=mech, sourceIndex=index,
                                template=self.templates[base], code=prefix + f"{i:03d}", skill=12 + i, fc=special,
                                kind=header["kind"], heat=heat, heatMin=0 if special else max(1, heat // 3),
                                reference=row, calls=cue(skill)))
        require(len(set(w["name"] for w in weapons)) == len(weapons) == 85, "Ambiguous equipment")
        return dict(file=name + ".waz", initializer=97, weapons=weapons, loadout=loadout, fc=SKILLS.index(signature))

    def convert(self, mech, item):
        skill = deepcopy(self.skills[mech][item["sourceIndex"]])
        converter = self.converter(mech, mech)
        slot = item["skill"] - 12
        converter.limits = event_limits(skill, item, mech.title(), slot)
        model = converter.convert(skill, kou_skill(self.dx, item["template"]), item["name"],
                                  item["code"], fc=item["fc"], fallback_proj=self.fallback)
        # Match the already tested DX scale for the corresponding hit sequence.
        row = self.dx["Tooru.mek"]["mekWeaponInfoMap"][str(item["reference"])]
        donor = self.dx["Tooru.waz"]["skillList"][row["wazSequence"]]
        values = [damage_list(h)[0] for h in hits(donor)]
        own = [damage_list(h)[0] for h in hits(model)]
        if len(own) != len(values):
            values = [max(1, min(180 if item["fc"] else 100, p * 3)) if p else 0 for p in own]
        values = [direct_power(mech.title(), slot, p) for p in values]
        apply_direct(model, item, values, item["reference"] <= 10)
        return strip_voice(model)

    def tune_projectiles(self, manifest, files):
        # A standalone root owns one line parent. The converter must never
        # place the child or tip directly in the player's spawn list.
        beam = {s["skillNameEnglish"] for s in self.fx.appended[self.fx.LF]}
        require(all("BFE_LINE449_" + kind in beam for kind in ("ROOT", "PARENT", "TIP", "CHILD")),
                "Incomplete satellite laser chain")
        base = {}
        for collection in self.shared.values():
            for skill in collection["skillList"]:
                found = re.search(r"透移植弾(\d+)", skill.get("skillNameJapanese", ""))
                if found:
                    base[int(found[1])] = [damage_list(h)[0] for h in hits(skill)]
        manifest["projectiles"] = {}
        for index, (group, seq) in sorted(self.fx.tcache.items()):
            manifest["projectiles"][str(index)] = [group, seq]
            action = self.fx.appended[group][seq - len(self.shared[group]["skillList"])]
            for i, hit in enumerate(hits(action)):
                damage = damage_list(hit)
                if damage[0] <= 0:
                    continue
                reference = base.get(index, [])
                power = reference[i] if i < len(reference) and reference[i] else min(115, max(12, damage[0] * 2))
                damage[0] = power
                hit["minDamage"] = max(1, power // 4)

    def utility(self, item, action):
        return item["sourceIndex"] in (170, 173)


def build(iso, tooru, eight, sprites, output, scratch):
    paths = sources(tooru)
    for name in ("WazaGroup.grp", "SeGroup.grp", "SpriteGroup.grp", "Tooru.mek",
                 "Tama02.waz", "Tama04.waz", "Laser.waz"):
        paths[name] = eight / name
    codec = Codecs(scratch)
    actions = NekoActions(codec.decode(paths), tooru, eight, sprites, iso)
    try:
        manifest, models = actions.build()
    finally:
        (scratch / "translation.txt").write_text(actions.report.dump(), encoding="utf-8", newline="\r\n")
    files = codec.encode(models)
    manifest["se"] = actions.sounds.render(files, "BFE6_", scratch)
    for name in manifest["shared"]:
        require(files[name].startswith(paths[name].read_bytes()), f"Existing projectile data changed in {name}")
    files["actions.json"] = json_bytes(manifest)
    output.mkdir(parents=True, exist_ok=True)
    for name, payload in files.items():
        (output / name).write_bytes(payload)
    print("Validated", len(manifest["characters"]), "players and", len(manifest["projectiles"]), "projectiles")
