"""Convert the two SLPM-65904 Leviathan arsenals over Tooru, trio and second."""
import argparse
from copy import deepcopy
from pathlib import Path
import struct

from pilots.leviathan.catalog import ROSTER, catalog
from pilots.leviathan.tuning import (configure_tama, is_movement, limits, player_move, tune_direct,
                                      tune_emitters, tune_projectiles)
from prepare import DISC, MEDIA, ROOT, Disc, cstring, digest, json_bytes, require, transcode
from pilots.second.actions import SecondSounds, overlay as trio_overlay, stages as prior_stages
from pilots.trio.actions import (Actions, SE_CATEGORY, bfe_waz, effect_target, glist, kou_skill,
                          objects, strip_voice)
from pilots.trio.codecs import Codecs, disc_sounds, read_json, sound_ogg


WORK = ROOT / "target/bfe-second-tmp/leviathan/actions"
DEST = MEDIA / "leviathan/actions"
SPRITES = MEDIA / "leviathan/sprites"


def stages():
    tooru, trio = prior_stages()
    previous, current = (read_json(ROOT / "target" / ("bfe-" + name + "-builds") / "latest.json")
                         for name in ("trio", "second"))
    require(Path(current["trioBuild"]) == Path(previous["buildRoot"]), "Second and trio builds disagree")
    return tooru, trio, Path(current["assetRoot"])


def overlay(tooru, trio, second):
    paths = trio_overlay(tooru, trio)
    require((second / "Tukina.waz").is_file() and not any(
        (second / (n.title() + ".waz")).exists() for n in ROSTER), "Expected second stage")
    for name in ("SeGroup.grp", "WazaGroup.grp", "SpriteGroup.grp", "Tooru.mek",
                 "Tama02.waz", "Tama04.waz", "Laser.waz"):
        paths[name] = second / name
    return paths


def ren_special(disc):
    # SE 179 (憐超技) is an ADX in the third SE_NAM bank, not a VAG in SE.MSB.
    archive = disc.files["VSE.AFS"]
    sig, count = struct.unpack("<4sI", disc.read(archive.child("header", 0, 0, 8)))
    index, = [i for i, key in enumerate(disc.aliases()) if key == "RENSP"]
    require(sig == b"AFS\0" and index < count, "Missing renSp")
    table = disc.read(archive.child("offsets", 0, 8, 8 * (count + 1)))
    offset, size = struct.unpack_from("<II", table, count * 8)
    require(size == count * 48, "Unexpected VSE name table")
    name = cstring(disc.read(archive.child("name", index, offset + 48 * index, 32)))
    require(name == "renSp.adx", "Unexpected renSp alias")
    return disc.read(archive.child(name, index, *struct.unpack_from("<II", table, 8 * index)))


class LeviathanSounds(SecondSounds):
    def __init__(self, tooru, trio, second, se_group, disc):
        super().__init__(tooru, trio, se_group, disc_sounds(disc))
        self.special = ren_special(disc)
        for i, item in enumerate(glist(se_group)[SE_CATEGORY]["seItems"]):
            name = item.get("seFileName", "")
            if name.upper().startswith("BFE4_"):
                require((second / (name + ".ogg")).is_file(), name)
                self.existing[name[5:].lower()] = i

    def frames(self, idx):
        if self.name(idx) == "renSp":
            _, rate, samples = struct.unpack_from(">BII", self.special, 7)
            return samples * 60 / rate
        return super().frames(idx)

    def render(self, files):
        rows = []
        for name, index in self.items.items():
            path = "BFE5_" + name + ".ogg"
            files[path] = transcode(self.special)[0] if name == "renSp" else sound_ogg(self.bank[name.lower()], WORK)
            rows.append(dict(category=self.cat, index=index, name=name, file=path))
        return rows


class LeviathanActions(Actions):
    roster = ROSTER
    catalog = staticmethod(catalog)
    sprites = SPRITES
    label = "ＢＦ５"

    def __init__(self, dx, tooru, trio, second, disc):
        with Disc(disc) as image:
            members = {m.name: m for m in image.allpac()}
            self.skills = {name: bfe_waz.named(image.read(members[name + ".WAZ"])) for name in ROSTER}
            tama = bfe_waz.named(image.read(members["TAMA.DAT"]))
            sounds = LeviathanSounds(tooru, trio, second, dx["SeGroup.grp"], image)
        configure_tama(tama)
        self.prepare(dx, tama, sounds)

    def convert(self, mech, item):
        skill = deepcopy(self.skills[mech][item["sourceIndex"]])
        player_move(skill, item)
        conv = self.converter(mech, mech)
        conv.limits = limits(skill, item)
        template = kou_skill(self.dx, item["template"])
        if item["name"] == "安らぎの歌":
            # The Kou FC projectile uses random directions and has no root.
            # Keep its FC screen events but use a fixed, muzzle-attached beam.
            template = deepcopy(template)
            for event in objects(template, 48):
                if (effect_target(event) or (-1,))[0] == 6:
                    fixed = next(o for o in objects(kou_skill(self.dx, 95), 48)
                                 if (effect_target(o) or (-1,))[0] == 6)
                    event.update(deepcopy(fixed))
        result = conv.convert(skill, template, item["name"],
                              item["code"], fc=item["fc"], fallback_proj=self.fallback)
        tune_direct(result, item)
        tune_emitters(result, item)
        return strip_voice(result)

    def utility(self, item, action):
        return is_movement(item, action)

    def tune_projectiles(self, manifest, files):
        tune_projectiles(self.fx, manifest, files)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--disc", type=Path, default=DISC)
    parser.add_argument("--preview", action="store_true", help="keep all results in target")
    args = parser.parse_args()
    roots = stages()
    paths = overlay(*roots)
    codec = Codecs(WORK)
    actions = LeviathanActions(codec.decode(paths), *roots, args.disc)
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
