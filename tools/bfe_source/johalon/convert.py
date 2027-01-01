"""One isolated process per actor, so identical upstream module names cannot leak across builds."""
import json
import os
from pathlib import Path
import shutil
import sys

SOURCE = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(SOURCE))

from johalon.bridge import Bridge, DX, stock
from johalon.pinned import PILOTS, sources
from prepare import ROOT, require


def effect_sprite(path):
    # JSON object keys must be converted back to the slot numbers used by Effect.spr.
    sprite = json.loads((Path(path).parents[1] / "bfe_spr/effect.json").read_bytes())
    for frame in sprite["frames"]:
        frame["rects"] = {int(k): rect for k, rect in frame["rects"].items()}
    return sprite


def list_sounds(semap, groups, category, sounds, files, report, reused=()):
    # All effects are already present in DX, Tooru or the previous PS2 batches. Preserve the donor
    # indices through conversion so the Java side can look them up by filename in the actual game.
    items = groups[category]["seItems"]
    for name, number in semap.items.items():
        if name in reused:
            continue
        require(number == len(items), f"Unexpected effect {name}/{number}")
        items.append(dict(existFlag=1, seItemName="BFE:" + name, seItemCodeName="BFE_" + name.upper(),
                          seFileName="BFE_" + name))


def attach(bridge):
    import bfe2bsdx_common as common
    import bfe2bsdx_effmap
    import bfe2bsdx_effspr
    import bfe2bsdx_eft
    import bfe2bsdx_waz

    common.porttool = bridge.convert
    common.jload = bridge.load
    import mech_build

    def stock_sprite(material, group):
        if group not in material.cache:
            name = material.SG[group]["spriteFileName"]
            material.cache[group] = (bridge.load(bridge.vanilla / "spm" / (name + ".json"))
                                     if (DX / "spm" / name).is_file() else None)
        return material.cache[group]

    work = bridge.home / "work"
    timing = json.loads((work / "timing.json").read_bytes())
    mech_build.Materials.spm = stock_sprite
    mech_build.add_se = list_sounds
    bfe2bsdx_waz.SeMap.frames = lambda self, i: timing.get((self.name(i) or "").lower())
    bfe2bsdx_effmap.load = bridge.effect_map
    bfe2bsdx_effspr.parse = effect_sprite
    bfe2bsdx_eft.decode_sheets = lambda source, dest: (work / "bfe_effect").as_posix()


def moribito(bridge, eight):
    """Reuse the actual Akao registration. Its battle data stays in our own JINKI layer."""
    base = bridge.home / "out/moribito/files"
    shutil.copytree(bridge.home / "out/genha/modified/files", base)
    shutil.copyfile(eight / "Akao.mek", base / "Akao.mek")
    table = base / "MekaGroup.grp"
    dump = bridge.home / "work/MekaGroup.grp.json"
    bridge.convert(["b2j", "bsdx", table, dump])
    registry = bridge.load(dump)
    rows = registry["mekaList"]
    require([r["mekaName"] for r in rows[103:]] == ["Tooru", "Genha"], "Unexpected precursor roster")
    rows.insert(103, dict(existFlag=1, mekaName="Akao", mekaCodeName="AKAO"))
    dump.write_text(json.dumps(registry, ensure_ascii=False), encoding="utf-8")
    bridge.convert(["j2b", dump, table])


def combat_script(file):
    # The pinned reference is a top-level script. Keep the two conversion passes and its
    # round-trip assertions. Our game owns the menu, registry rows, archive writer and loader.
    code = file.read_text(encoding="utf-8-sig")
    body, rest = code.split("# dat tables", 1)
    tuned = rest.split(" I2. ", 1)[1].split("\n", 1)[1].split("B.make_pac(BFILES", 1)[0]
    code = body + "\n" + tuned
    for target in ("W + '/check'", "FILES", "d_"):
        code = code.replace(f"shutil.rmtree({target}, ignore_errors=True)", "pass")
    code = code.replace("    raise FileNotFoundError(name)", "    return local_stock(name)")
    code = code.replace("DXSPM = EXT + '/NeXAS_DX/src/main/resources/game/bsdx/spm'", "DXSPM = local_dxspm")
    require("rmtree(" not in code and "B.make_pac(" not in code and "tune_enemy.apply(" in code,
            "Unexpected combat driver")
    return compile(code, str(file), "exec")


def convert(kit, actor, eight):
    require(actor in PILOTS and kit.resolve() == kit and kit.is_relative_to(ROOT / "target"),
            "Expected a private v3 workspace")
    sources(kit)
    folder = kit / "mods/mechs" / actor
    driver = folder / "build.py"
    sys.path[:0] = [str(folder), str(kit / "tools")]
    os.environ.update(BSDX_PROJ=kit.as_posix(), BSDX_MOD_KIT=kit.as_posix(), BSDX_EXT=ROOT.parent.as_posix())
    os.environ.pop("OGG_CACHE", None)
    bridge = Bridge(kit)
    attach(bridge)
    import mech_config as config
    require(config.WORK_DIR == f"work/{actor}" and config.OUT_DIR == f"out/{actor}"
            and not (kit / config.WORK_DIR).exists() and not (kit / config.OUT_DIR).exists(),
            "Use a fresh private actor directory")
    if actor == "tooru":
        # The PS2 description corrects one typo in the original PC text. Only adapt the old
        # input guard. The new description and all balance rules are the published ones.
        import modified_tweaks
        gravity = modified_tweaks.p("MOD_DESC", "desc")["グラビティフィールド"]
        require("使いやすいく" in gravity["old"], "Unexpected Gravity Field description")
        gravity["old"] = gravity["old"].replace("使いやすいく", "使いやすく")
    elif actor == "genha":
        bridge.load(bridge.vanilla / "waz/Gilberto.waz.json")
    else:
        moribito(bridge, eight)
    exec(combat_script(driver), dict(__name__="__main__", __file__=str(driver),
                                     local_stock=stock, local_dxspm=(DX / "spm").as_posix()))


if __name__ == "__main__":
    convert(Path(sys.argv[1]), sys.argv[2], Path(sys.argv[3]))
