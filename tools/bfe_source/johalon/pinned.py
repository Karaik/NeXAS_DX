"""Read the pinned MIT converter sources. Never install an external game patch or DLL."""
from hashlib import sha256
from pathlib import Path
import io
import os
import subprocess
import tarfile

from prepare import ROOT, require


COMMIT = "59694f9f98646dc39971deebf40f515b3f8543e5"
CODE_SHA = "5c9b455add182552edacb0dda9826061ee2920b1b66413f30d829da673832fd0"
SNAPSHOT = ROOT / "target/bfe-mechmods-kit"
MOD = Path(os.environ.get("BSDX_MECH_MODS", ROOT.parent / "BsdxMechMods"))
TABLES = {
    "moribito": ("weapon_list_moribito_ja.csv", "9b230169fecae34131c111176f6986ed1accca399494638765e60fd0b680338e"),
    "tooru": ("weapon_list_ja.csv", "69c6b7f35779b6dfdcc086e9d6e002c4b048cba7cd41be9a6efe3e2e65a81204"),
    "genha": ("weapon_list_genha_ja.csv", "9773a65535697f8e6e31d000b934b133428f78b3e969d7c0ac4a25769d8dffb1"),
    "leviathan": ("weapon_list_leviathan_ja.csv", "a41148d1918125ce5e5b7e561507f1f686564b3a738fc00da6167bba310577fc"),
}
TOOLS = ("bfe2bsdx_ai bfe2bsdx_balance bfe2bsdx_basic bfe2bsdx_combo_v3 bfe2bsdx_common "
         "bfe2bsdx_effmap bfe2bsdx_effspr bfe2bsdx_eft bfe2bsdx_icons bfe2bsdx_line "
         "bfe2bsdx_modified_behavior bfe2bsdx_spm bfe2bsdx_tama bfe2bsdx_waz bfe_gr2 "
         "bfe_waz bsdx_dat cpu_heat enemy_tune mech_build mech_ids mek_material "
         "modified_ground_armor modified_tweaks nexaspac provenance select_art select_layout weapon_table")
PILOTS = ("tooru", "genha", "leviathan")
FILES = ["LICENSE", "tools/bfe_waz_fields.json", "tools/harness/PortTool.java",
         "mods/mechs/genha/modified_genha.py", "mods/mechs/leviathan/texts.py",
         *(f"tools/{name}.py" for name in TOOLS.split()),
         *(f"mods/mechs/{name}/{file}.py" for name in PILOTS for file in ("build", "mech_config", "tune_enemy"))]


def signature(data):
    h = sha256()
    for name in sorted(FILES):
        h.update(name.encode() + b"\0" + sha256(data[name].replace(b"\r\n", b"\n")).digest())
    return h.hexdigest()


def tables():
    for name, expected in TABLES.values():
        value = (MOD / name).read_bytes().replace(b"\r\n", b"\n")
        require(sha256(value).hexdigest() == expected, f"Expected BsdxMechMods v3.0.0 {name}")


def sources(folder):
    """No unreviewed .py, .pth or compiled modules from a shared checkout enter the build."""
    data = {}
    for name in FILES:
        source = folder / name
        require(source.is_file() and source.resolve() == source.absolute() and source.stat().st_size < 1024**2,
                f"Missing or redirected tool {source}")
        data[name] = source.read_bytes().replace(b"\r\n", b"\n")
    require(signature(data) == CODE_SHA, f"Expected johalon/BsdxModKit {COMMIT}")
    return data


def write_sources(folder, data):
    require(signature(data) == CODE_SHA, "Unexpected BsdxModKit source revision")
    require(folder.resolve() == folder.absolute() and folder.is_relative_to(ROOT / "target"),
            "Converter workspace must stay under target")
    for name in FILES:
        file = folder / name
        require(file.resolve() == file.absolute(), f"Redirected converter file {name}")
        file.parent.mkdir(parents=True, exist_ok=True)
        if file.exists():
            require(file.read_bytes() == data[name], f"Existing converter file changed: {name}")
        else:
            with file.open("xb") as stream:
                stream.write(data[name])


def fetch():
    """Only invoked by --fetch-kit. The pinned development archive contains code and documentation."""
    archive = subprocess.check_output(["gh", "api", f"repos/johalon/BsdxModKit/tarball/{COMMIT}"])
    data = {}
    with tarfile.open(fileobj=io.BytesIO(archive), mode="r:gz") as source:
        for entry in source:
            name = entry.name.partition("/")[2]
            if name in FILES:
                require(entry.isfile() and entry.size < 1024**2 and name not in data, f"Bad kit entry {name}")
                data[name] = source.extractfile(entry).read().replace(b"\r\n", b"\n")
    require(set(data) == set(FILES), "Incomplete BsdxModKit source snapshot")
    write_sources(SNAPSHOT, data)
