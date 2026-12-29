"""Convert the second three BFE characters on top of the installed Tooru + trio stages."""
import argparse
from copy import deepcopy
from pathlib import Path

from prepare import DISC, MEDIA, ROOT, Disc, digest, json_bytes, require
from pilots.second.catalog import BASES, ROSTER, catalog
from pilots.trio.actions import (Actions, Projectiles, SE_CATEGORY, Sounds, bfe_waz, glist, kou_skill,
                          set_effect_target, strip_voice)
from pilots.trio.codecs import Codecs, disc_sounds, read_json, sources
from pilots.second.tuning import (configure_tama, limits, player_move, tune_direct, tune_emitters,
                                   tune_projectiles)


WORK = ROOT / "target/bfe-second-tmp/actions"
DEST = MEDIA / "second/actions"
SPRITES = MEDIA / "second/sprites"


def stages():
    tooru, trio = (read_json(ROOT / "target" / ("bfe-" + name + "-builds") / "latest.json")
                   for name in ("playable", "trio"))
    require(Path(trio["tooruBuild"]) == Path(tooru["buildRoot"]), "Trio and Tooru builds disagree")
    return Path(tooru["assetRoot"]), Path(trio["assetRoot"])


def overlay(tooru, trio):
    require((trio / "Genha.waz").is_file() and (trio / "TrioEft.spm").is_file(), "Missing trio stage")
    require(not any((trio / (name.title() + ".waz")).exists() for name in ROSTER),
            "Expected the trio stage before adding the second wave")
    result = sources(tooru)
    for name in ("SeGroup.grp", "WazaGroup.grp", "SpriteGroup.grp", "Tama02.waz",
                 "Tama04.waz", "Laser.waz", "Tooru.mek"):
        result[name] = trio / name
    return result


class SecondSounds(Sounds):
    def __init__(self, tooru, trio, se_group, bank):
        super().__init__(tooru, se_group, bank)
        for i, item in enumerate(glist(se_group)[SE_CATEGORY]["seItems"]):
            name = item.get("seFileName", "")
            if name.upper().startswith("BFE3_"):
                require((trio / (name + ".ogg")).is_file(), name)
                self.existing[name[5:].lower()] = i

    def render(self, files):
        return super().render(files, "BFE4_", WORK)


class SecondProjectiles(Projectiles):
    def chain_has_laser(self, ti, seen=None):
        # A mine and a moving orb both deploy a line later in their flight.
        return ti not in (247, 399) and super().chain_has_laser(ti, seen)

    def line_chain(self, name, ti, proj, mech_tip=None, life=None):
        if ti in (76, 80):
            # Kou's 56 and 60 are decorative sparks. Use live line parents
            # while retaining the BFE segment sprites, sounds and hit events.
            # Separate donors also isolate the two moves based on TAMA 80.
            donor = 383 if name == "サンダーストーム" else 239
            parent = self.SH[self.LF]["skillList"][donor]
            require("ライン親" in parent["skillNameJapanese"], f"Missing electric line {donor}")
            proj = deepcopy(proj)
            set_effect_target(proj, (self.LF, donor))
        return super().line_chain(name, ti, self.wire if ti == 248 else proj, mech_tip, life)


class SecondActions(Actions):
    roster = ROSTER
    catalog = staticmethod(catalog)
    sprites = SPRITES
    projectiles = SecondProjectiles
    label = "ＢＦ４"

    def __init__(self, dx, tooru, trio, disc):
        with Disc(disc) as image:
            members = {m.name: m for m in image.allpac()}
            self.skills = {name: bfe_waz.named(image.read(members[name + ".WAZ"])) for name in BASES}
            tama = bfe_waz.named(image.read(members["TAMA.DAT"]))
            bank = disc_sounds(image)
        configure_tama(tama)
        self.prepare(dx, tama, SecondSounds(tooru, trio, dx["SeGroup.grp"], bank))

    def anim_base(self, mech, source):
        return BASES[source]

    def convert(self, mech, item):
        source = item["source"]
        skill = deepcopy(self.skills[source][item["sourceIndex"]])
        player_move(skill, item)
        conv = self.converter(mech, source)
        conv.limits = limits(skill, item)
        result = conv.convert(skill, kou_skill(self.dx, item["template"]), item["name"],
                              item["code"], fc=item["fc"], fallback_proj=self.fallback)
        tune_direct(result, item)
        tune_emitters(result, item, self.fx.wire)
        return strip_voice(result)

    def tune_projectiles(self, manifest, files):
        tune_projectiles(self.fx, manifest, files)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--disc", type=Path, default=DISC)
    parser.add_argument("--preview", action="store_true", help="keep all results in target")
    args = parser.parse_args()
    tooru, trio = stages()
    paths = overlay(tooru, trio)
    codec = Codecs(WORK)
    actions = SecondActions(codec.decode(paths), tooru, trio, args.disc)
    manifest, models = actions.build()
    (WORK / "report.txt").write_text(actions.report.dump(), encoding="utf-8", newline="\r\n")
    files = codec.encode(models)
    manifest["se"] = actions.sounds.render(files)
    for name in manifest["shared"]:
        require(files[name].startswith(paths[name].read_bytes()), f"Existing actions changed in {name}")
    files["actions.json"] = json_bytes(manifest)
    target = WORK if args.preview else DEST
    target.mkdir(parents=True, exist_ok=True)
    for name, content in files.items():
        (target / name).write_bytes(content)
        print(name, len(content), digest(content))


if __name__ == "__main__":
    main()
