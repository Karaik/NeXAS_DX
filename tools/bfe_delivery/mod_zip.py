"""Export an installed eight-player release as a local mod-only ZIP, or verify it with --check."""
import argparse
from hashlib import file_digest
import os
from pathlib import Path
import re
import tempfile
from zipfile import ZIP_STORED, ZipFile

import named
import publish as base
from pac import require


OUTPUT = base.TARGET / "BHE_BFE_Mod.zip"
INSTALL = """## 安装到独立的 DiveX 1.08 副本

1. 关闭游戏，备份原程序、配置和存档。先将本压缩包解压到一个空目录。
2. 把原版 DiveX 1.08 的游戏文件复制到解压后的 `game` 目录，遇到同名文件选择跳过。保留原版 `Update.pac` 和 `Update2.pac`，避免混入其他 MOD 的追加包。
3. 确认 `game` 下的 `BaldrSky.exe`、`Config.pac` 和 01、02、03、05 均来自本压缩包。双击 `game/BaldrSky.exe` 启动。
4. 保留上一级的 04、备用 05 和切换脚本。更换透的语音前请关闭游戏。

"""


def sources():
    """Always export the default layout, even when the player has selected bank two."""
    data = named.check_installed()
    root = base.RELEASE
    game = root / "game"
    alt = named.alternate_active()
    members = {}
    for name in (base.EXE, named.CONFIG, "01ModBhe.pac", "02ModBhe.pac", "03ModBfe.pac", named.PATCH):
        source = root if alt and name == named.PATCH else game
        members["game/" + name] = (base.bounded(source / name, root), data["gameFiles"][name])
    parked = game if alt else root
    members[named.VOICE] = (base.bounded(parked / named.VOICE, root), data["tooruVoice"]["alternate"])
    members[named.PATCH] = (base.bounded(parked / named.PATCH, root), data["eightUpdate"]["alternate"])
    members[base.SWITCH] = (base.bounded(root / base.SWITCH, root), data["tooruVoice"]["switch"])
    raw = base.bounded(root / base.MANUAL, root).read_bytes()
    require(base.info(raw)["sha256"] == data["manualSha256"], "Player guide changed")
    # The downloadable guide must work outside the checkout. Retain external
    # reference links and omit repository-only links to local test evidence.
    guide = raw.decode("utf-8").replace("\r\n", "\n")
    guide = re.sub(r"\[[^\]\n]+\]\(<?(?:\.\./)+[^)\n]+\)", "", guide)
    guide = re.sub(r"[ \t·]+$", "", guide, flags=re.MULTILINE)
    title, _, rest = guide.partition("\n")
    manual = base.textbytes(title + "\n\n" + INSTALL + rest.strip() + "\n")
    members[base.MANUAL] = (manual, base.info(manual))
    return members


def verify(path, members):
    with ZipFile(path) as archive:
        require(sorted(archive.namelist()) == sorted(members), "Unexpected, missing or duplicate mod ZIP members")
        for name, (_, expected) in members.items():
            with archive.open(name) as stream:
                require(archive.getinfo(name).file_size == expected["size"]
                        and file_digest(stream, "sha256").hexdigest() == expected["sha256"],
                        f"Unexpected mod ZIP bytes for {name}")


def export(*, check=False):
    path = base.bounded(OUTPUT, base.TARGET)
    members = sources()
    if os.path.lexists(path):
        verify(path, members)
        return path
    require(not check, f"Missing export {path}")
    # PACs are already compressed. Stream them directly and publish only
    # after checking every hash. Never create an uncompressed staging tree.
    with tempfile.TemporaryDirectory(dir=path.parent, prefix=".mod-export-") as temp:
        candidate = Path(temp) / path.name
        with ZipFile(candidate, "x", compression=ZIP_STORED) as archive:
            for name, (source, _) in members.items():
                if isinstance(source, bytes):
                    archive.writestr(name, source)
                else:
                    archive.write(source, name)
        verify(candidate, members)
        if os.name == "nt":
            candidate.rename(path)  # Win32 rejects a concurrently created destination.
        else:
            os.link(candidate, path)
    return path


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true")
    output = export(check=parser.parse_args().check)
    print(output, output.stat().st_size, "bytes")
