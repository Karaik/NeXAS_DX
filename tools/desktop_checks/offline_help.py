"""Render the local HTML guides from the same Markdown and numbered screenshots used on GitHub."""
from __future__ import annotations

import argparse
import base64
import html
import re
from pathlib import Path
from urllib.parse import quote, unquote, urlsplit

from bs4 import BeautifulSoup
from markdown_it import MarkdownIt

ROOT = Path(__file__).resolve().parents[2]
DOCS = ROOT / "docs"
PAGES = {
    "stage-studio.md": ("使用说明.html", "studio", "Stage Studio"),
    "workspace.md": ("使用说明.html", "converter", "Workspace"),
    "bin-pseudo-editor.md": ("使用说明.html", "script", "BIN Editor"),
    "sfw.md": ("SFW.html", "sfw", "纯文字模式"),
}
REMOTE = "https://github.com/Karaik/NeXAS_DX/blob/v1.5.0/"
STYLE = """
:root { color-scheme: light dark; --ink:#192230; --muted:#596677; --paper:#fff; --alt:#f6f7fa; --rule:#dfe3e9; --accent:#9e4107 }
@media(prefers-color-scheme:dark) {
 :root { --ink:#edf2f8; --muted:#bdc7d4; --paper:#131a23; --alt:#1b2633; --rule:#354150; --accent:#ffb36b }
}
* { box-sizing:border-box }
body { margin:0; color:var(--ink); background:var(--paper); font:16px/1.76 "Segoe UI","Microsoft YaHei UI",sans-serif }
a { color:var(--accent); text-underline-offset:.2em }
main,nav { width:min(1100px,93%); margin:auto }
header { position:sticky; top:0; background:var(--paper); border-bottom:1px solid var(--rule) }
nav { display:flex; flex-wrap:wrap; align-items:center; gap:8px 20px; padding:13px 0; font-size:14px }
nav b { margin-right:auto; font-size:17px }
nav a { font-weight:600; text-decoration:none }
main { padding-bottom:84px }
section, h1,h2,h3 { scroll-margin-top:96px }
section + section { border-top:2px solid var(--rule); margin-top:60px }
h1 { font-size:32px; line-height:1.3; margin-top:38px }
h2 { font-size:23px; margin-top:36px }
h3 { font-size:18px }
h1,h2,h3 { line-height:1.35 }
.table { overflow:auto; margin:16px 0 24px; border:1px solid var(--rule); border-radius:10px }
table { border-collapse:collapse; width:100%; min-width:540px; font-size:15px; line-height:1.65 }
th,td { text-align:left; padding:9px 14px; vertical-align:top; border-bottom:1px solid var(--rule) }
tr:last-child td { border-bottom:0 }
td:first-child { white-space:nowrap }
th,tbody tr:nth-child(even) { background:var(--alt) }
img { display:block; margin:20px auto; max-width:100%; height:auto; border:1px solid var(--rule); border-radius:10px; cursor:zoom-in }
code { padding:.15em .24em; border-radius:4px; background:var(--alt); font: .95em Consolas,monospace }
pre { background:var(--alt); padding:15px 19px; border-radius:10px; overflow:auto }
pre code { font-size:14px; line-height:1.55 }
blockquote { border-left:3px solid var(--accent); color:var(--muted); margin:1em 0; padding:0 16px }
dialog { border:0; border-radius:10px; padding:0; max-width:97vw; max-height:96vh; overflow:auto }
dialog::backdrop { background:#151c27d9 }
dialog img { max-width:none; border:none; margin:0; cursor:zoom-out }
@media print { header {position:static} .table {overflow:visible} tr {break-inside:avoid} }
"""
SCRIPT = """
const modal = document.querySelector("dialog");
document.querySelectorAll("main img").forEach(pic => {
  function zoom() { modal.replaceChildren(pic.cloneNode(false)); modal.showModal(); }
  pic.tabIndex = 0;
  pic.addEventListener("click", zoom);
  pic.addEventListener("keydown", e => { if (e.key === "Enter") zoom(); });
});
modal.addEventListener("click", () => modal.close());
"""


def fragment(title):
    return re.sub(r"[^\w\- ]", "", title.lower()).strip().replace(" ", "-")


def article(name):
    renderer = MarkdownIt("commonmark", {"html": False}).enable("table")
    block = BeautifulSoup(renderer.render((DOCS / name).read_text(encoding="utf-8")), "html.parser")
    for title in block.find_all(["h1", "h2", "h3"]):
        title["id"] = PAGES[name][1] + "-" + fragment(title.get_text())
    for table in block.find_all("table"):
        table.wrap(block.new_tag("div", attrs={"class": "table"}))
    for image in block.find_all("img"):
        file = (DOCS / unquote(image["src"])).resolve()
        if not file.is_relative_to(ROOT / "docimages/readme") or file.suffix not in {".webp", ".png"}:
            raise ValueError(file)
        encoded = base64.b64encode(file.read_bytes()).decode("ascii")
        image["src"] = "data:image/" + file.suffix[1:] + ";base64," + encoded
    for link in block.find_all("a", href=True):
        url = urlsplit(link["href"])
        if url.scheme in {"http", "https"}:
            continue
        path = unquote(url.path) or name
        anchor = unquote(url.fragment)
        if path in PAGES:
            file, key, _ = PAGES[path]
            prefix = "" if file == PAGES[name][0] else file
            link["href"] = prefix + "#" + key + ("-" + anchor if anchor else "")
        else:
            local = (DOCS / path).resolve().relative_to(ROOT)
            link["href"] = REMOTE + quote(local.as_posix()) + ("#" + quote(anchor) if anchor else "")
    return f'<section id="{PAGES[name][1]}">{block}</section>'


def write(folder):
    base = ROOT / "target"
    if not folder.is_relative_to(base) or base != base.resolve() or folder.resolve() != folder:
        raise ValueError("Choose a local directory under target")
    folder.mkdir(parents=True, exist_ok=True)
    links = "".join(f'<a href="{file}#{key}">{label}</a>' for file, key, label in PAGES.values())
    for target in dict.fromkeys(p[0] for p in PAGES.values()):
        body = "".join(article(name) for name, info in PAGES.items() if info[0] == target)
        title = html.escape(target.removesuffix(".html"))
        page = f"""<!doctype html>
<html lang="zh-CN"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>NeXAS 1.5 · {title}</title><style>{STYLE}</style></head>
<body><header><nav><b>NeXAS · 1.5</b>{links}</nav></header>
<main>{body}</main>
<dialog aria-label="放大图片，点击图片或按 Esc 关闭"></dialog>
<script>{SCRIPT}</script></body></html>
"""
        output = folder / target
        if output.exists():
            raise FileExistsError(output)
        output.write_text(page, encoding="utf-8", newline="\r\n")
        print(target, output.stat().st_size, "bytes", page.count("data:image/"), "inline images")


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--out", type=Path, required=True)
    write(cli.parse_args().out.absolute())
