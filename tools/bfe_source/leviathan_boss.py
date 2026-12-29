"""Boss-scale Reika and Ren for the managed EIGHT stage.

Use the original source cuts before resampling. The earlier small character
inputs remain read-only and can still be checked with their original tools.
"""
import argparse
from pathlib import Path
import shutil
from tempfile import TemporaryDirectory

from PIL import Image

from pilots.leviathan.actions import LeviathanActions, overlay, stages
from pilots.leviathan.finishers import center_finish, pull_field, pull_pages, tenfold_projectiles
from pilots.leviathan.sprites import MAIN, full_resolution, player_sprite
from prepare import DISC, MEDIA, ROOT, json_bytes, require
from pilots.second.sprites import check_events, verify_visible
from pilots.trio.actions import references
from pilots.trio.codecs import Codecs, KIT, read_json
from pilots.trio.tuning import damage_list, hits
from pilots.trio.sprites import SKILL, convert_mech, read_form, save_spm, staged_sprites


def scale(values):
    # 288×296 -> 216×222, body 192×192 -> 144×144. Keep the same transform
    # on source chips, drawing coordinates, contact boxes and projectile origins.
    return tuple(round(v * 3 / 4) for v in values)


def split_wide(sprite, folder):
    # The first two sheets are wider than 1024 px at boss scale. Split at
    # an actual boundary between columns, never through an individual cell.
    for index, name in enumerate(tuple(sprite["images"])):
        path = folder / (name + ".png")
        with Image.open(path) as sheet:
            if sheet.width <= 1024:
                continue
            parts = [p for f in sprite["frames"] for p in f["parts"] if p["image"] == index]
            cuts = {p["src"][0] for p in parts}
            valid = [x for x in cuts if 0 < x <= 1024 and sheet.width - x <= 1024 and
                     not any(p["src"][0] < x < p["src"][2] for p in parts)]
            require(valid, f"No safe column boundary for {name}")
            cut = min(valid, key=lambda x: (abs(sheet.width - 2 * x), x))
            left = sheet.crop((0, 0, cut, sheet.height))
            right = sheet.crop((cut, 0, sheet.width, sheet.height))
        second = name + "_right"
        new = len(sprite["images"])
        sprite["images"].append(second)
        left.save(path)
        right.save(folder / (second + ".png"))
        for part in parts:
            l, t, r, b = part["src"]
            if l >= cut:
                part.update(image=new, src=(l - cut, t, r - cut, b))


def sprites(iso, work, dest):
    with staged_sprites(iso, KIT, work) as (disc, lookup, kits, scratch):
        lookup = full_resolution(disc, lookup)
        for unit, name in MAIN.items():
            source, records, events = read_form(disc, lookup, unit, kits[2], scratch / "original" / unit)
            scaled = scratch / "combat" / unit
            sprite, recovered = player_sprite(source, scratch / "original" / unit, scaled, events, scale)
            split_wide(sprite, scaled / "source")
            output = dest / unit
            spm, report = convert_mech(kits[0], sprite, events, scaled, name, workspace=work, output_dir=output)
            stock = spm["pageData"][0]
            require((stock["pageWidth"], stock["pageHeight"]) == (216, 222), "Wrong shell size")
            require(tuple(stock["hitRects"][0]["hitRect"].values()) == (-72, -72, 72, 72), "Wrong shell body")
            if unit == "LEVIATHAN2":
                pull_pages(spm)
            verify_visible(spm, output)
            detail = dict(source=records, report=dict(report), scale=[3, 4], recoveredAttacks=recovered,
                          attackEvents=check_events(unit, events, spm, SKILL, 8))
            save_spm(unit, name, output, spm, detail)
            # Used by the action translator to preserve original slot timing.
            shutil.copyfile(scratch / "original" / unit / (unit.lower() + ".spr.json"),
                            output / (unit.lower() + ".spr.json"))


def strengthen(action, ratio):
    # Hit count, locks, combo corrections, and the zero-power pull before
    # 永遠の世界 are intentional. Increase strength without extra emitters.
    for hit in hits(action):
        damage = damage_list(hit)
        if damage[0] > 0:
            damage[0] = round(damage[0] * ratio)
            hit["minDamage"] = min(damage[0], round(hit["minDamage"] * ratio))


class BossActions(LeviathanActions):
    def __init__(self, models, roots, disc, sprites):
        super().__init__(models, *roots, disc)
        self.sprites = sprites
        # The trap must trigger before the two enlarged bodies collide.
        self.fx.tama[372]["phases"][0]["p_dist_in"] = 122
        for phase in self.fx.tama[342]["phases"]:
            for event in phase["events"]:
                for key in ("init", "final", "step"):
                    values = event["zoom"][key]
                    event["zoom"][key] = [2 * v if v > 0 else v for v in values]

    def convert(self, mech, item):
        item["boss"] = True
        action = super().convert(mech, item)
        strengthen(action, 1.50 if item["fc"] else 1.65)
        if item["name"] == "永遠の世界":
            require(mech == "LEVIATHAN2" and item["fc"], "Unexpected user of Ren's FC")
            pull_field(action)
        return action

    def build(self):
        manifest, files = super().build()
        center_finish(manifest, files)
        return manifest, files

    def tune_projectiles(self, manifest, files):
        super().tune_projectiles(manifest, files)
        # fx.appended includes only this batch's private children and line
        # parents. Earlier actors' shared projectile indices are immutable.
        for group, skills in self.fx.appended.items():
            for skill in skills:
                strengthen(skill, 1.65 if group == self.fx.LF else 1.8)
        tenfold_projectiles(self.fx, manifest, files, references)


def prepare(destination, media, iso):
    destination = destination.absolute()
    require(destination == destination.resolve() and destination.is_relative_to(ROOT / "target")
            and not destination.exists(), "Use a fresh boss input directory under target")
    dest = destination / "leviathan"
    dest.mkdir(parents=True)
    with TemporaryDirectory(dir=destination.parent, prefix="leviathan-") as tmp:
        work = Path(tmp)
        stage = work / "sprites"
        sprites(iso, work, stage)
        for unit, name in MAIN.items():
            target = dest / "sprites" / unit
            target.mkdir(parents=True)
            shutil.copytree(stage / unit / "png", target / "png")
            shutil.copyfile(stage / unit / (name + ".spm"), target / (name + ".spm"))
        roots = stages()
        paths = overlay(*roots)
        codec = Codecs(work)
        translator = BossActions(codec.decode(paths), roots, iso, stage)
        catalog, models = translator.build()
        entries = codec.encode(models)
        prior = media / "leviathan/actions"
        effects = read_json(prior / "actions.json")["se"]
        require([(row["name"], row["index"]) for row in effects] == list(translator.sounds.items.items()),
                "Boss effect bank changed")
        catalog["se"] = effects
        entries["actions.json"] = json_bytes(catalog)
        output = dest / "actions"
        output.mkdir()
        for row in effects:
            key = row["file"]
            require(Path(key).name == key and key.endswith(".ogg"), "Unexpected effect filename")
            shutil.copyfile(prior / key, output / key)
        for name, data in entries.items():
            if name in catalog["shared"]:
                require(data.startswith(paths[name].read_bytes()), "Changed upstream action " + name)
            (output / name).write_bytes(data)
        # Reuse the two previously verified menu and voice sets exactly.
        shutil.copytree(media / "leviathan/media", dest / "media")
        print("Boss body, hitboxes, projectiles and material inputs verified.")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--disc", type=Path, default=DISC)
    parser.add_argument("--media", type=Path, default=MEDIA)
    parser.add_argument("--output", type=Path, required=True)
    options = parser.parse_args()
    prepare(options.output, options.media, options.disc)
