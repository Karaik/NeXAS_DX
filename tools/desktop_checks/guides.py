"""Generate guide callouts from the actual JavaFX snapshots. Never synthesise a control or test value."""
from __future__ import annotations

import argparse
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parents[2]
FONT = "C:/Windows/Fonts/segoeuib.ttf"
SCALE = 3
AMBER = "#ffb448"
INK = "#442006"


def load(folder: Path, name: str, size=None, masks=()):
    with Image.open(folder / (name + ".png")) as opened:
        src = opened.convert("RGB")
    if size and any(abs(a - b) > 1 for a, b in zip(src.size, size)):
        raise ValueError(f"{name} expected {size}, got {src.size}")
    pen = ImageDraw.Draw(src)
    # Cover the machine-specific prefix only. Preserve filenames, counters and source layers.
    for rect in masks:
        pen.rounded_rectangle(rect, radius=3, fill="#cbd2da")
    return src


def annotate(image, labels, border=30, dark=False):
    base = Image.new("RGB", (image.width + border * 2, image.height + border * 2),
                     "#10161f" if dark else "#ffffff")
    base.paste(image, (border, border))
    overlay = Image.new("RGBA", (base.width * SCALE, base.height * SCALE))
    draw = ImageDraw.Draw(overlay)
    font = ImageFont.truetype(FONT, 16 * SCALE)

    def xy(x, y):
        return round((x + border) * SCALE), round((y + border) * SCALE)

    for number, (x0, y0, x1, y1), (cx, cy) in labels:
        if not (-border + 17 <= cx <= image.width + border - 17
                and -border + 14 <= cy <= image.height + border - 14):
            raise ValueError(f"Clipped guide label {number}")
        target = xy(min(x1, max(x0, cx)), min(y1, max(y0, cy)))
        points = [xy(cx, cy), target]
        box = xy(x0, y0) + xy(x1, y1)
        for width, color in [(4, "#713408"), (2, AMBER)]:
            draw.line(points, fill=color, width=width * SCALE)
            draw.rounded_rectangle(box, radius=8 * SCALE, outline=color, width=width * SCALE)
        tag = xy(cx - 16, cy - 13) + xy(cx + 16, cy + 13)
        draw.rounded_rectangle(tag, radius=7 * SCALE, fill=INK, outline=AMBER, width=2 * SCALE)
        draw.text(xy(cx, cy - 1), f"{number:02d}", font=font, anchor="mm", fill="#fff9ed")
    overlay = overlay.resize(base.size, Image.Resampling.LANCZOS)
    base.paste(overlay, mask=overlay.getchannel("A"))
    return base


def pair(before, after, cap1="Before", cap2="v1.5.0"):
    width = max(before.width, after.width)
    height = max(before.height, after.height)
    target = Image.new("RGB", (width * 2 + 20, height + 58), "#19212c")
    font = ImageFont.truetype(FONT, 23)
    for i, (img, caption) in enumerate(((before, cap1), (after, cap2))):
        x = i * (width + 20)
        target.paste(img, (x, 58))
        ImageDraw.Draw(target).text((x + 20, 28), caption, fill=AMBER if i else "#e4e9f1", anchor="lm", font=font)
    return target


def save(image, file):
    file.parent.mkdir(parents=True, exist_ok=True)
    if file.exists():
        raise FileExistsError(file)
    if file.suffix == ".png":
        image.save(file, optimize=True)
    else:
        image.save(file, quality=91, method=5)
    print(file.name, image.size, file.stat().st_size)


def studio(src, dest):
    guide = dest / "guide"

    def stage(name):
        return load(src, name, (1480, 920))

    visual = stage("guide-studio")
    save(pair(visual, stage("guide-sfw"), "110   /   Deployment", "110   /   SFW"), dest / "stage-views.webp")
    save(annotate(visual, [
        (1, (139, 9, 442, 52), (470, 30)),
        (2, (948, 9, 1074, 51), (921, 29)),
        (3, (1241, 10, 1354, 52), (1297, -9)),
        (4, (4, 678, 230, 741), (252, 662)),
        (5, (923, 72, 1160, 110), (897, 91)),
        (6, (513, 255, 932, 369), (722, 224)),
        (7, (646, 540, 775, 649), (806, 585)),
        (8, (255, 752, 1166, 878), (972, 905)),
        (9, (1025, 113, 1089, 149), (998, 133)),
        (10, (1354, 9, 1467, 52), (1411, -9)),
        (40, (1130, 9, 1181, 51), (1155, -9)),
        (50, (1075, 9, 1128, 51), (1101, -9))
    ]), dest / "stage-studio.webp")

    fields = Image.new("RGB", (1120, 710), "#edf0f3")
    points = []
    panels = [
        (visual, [(11, 64, 294), (12, 299, 345), (13, 397, 445), (14, 448, 508), (15, 512, 571)]),
        (stage("guide-details"), [(16, 97, 209), (17, 214, 339), (18, 344, 405), (19, 418, 672)]),
        (stage("guide-waves"), [(20, 63, 240), (21, 248, 387), (22, 400, 556)])
    ]
    for i, (screen, groups) in enumerate(panels):
        x = i * 375 + 52
        fields.paste(screen.crop((1175, 62, 1480, 752)), (x, 10))
        for index, top, bottom in groups:
            points.append((index, (x + 9, top + 10, x + 296, bottom + 10), (x - 23, (top + bottom) // 2 + 10)))
    save(annotate(fields, points, border=8), guide / "inspector.webp")
    save(annotate(load(src, "maps", (746, 637)), [
        (23, (21, 18, 605, 62), (42, -7)),
        (24, (607, 18, 728, 62), (669, -7)),
        (25, (21, 70, 723, 549), (-6, 102))
    ]), guide / "maps.webp")
    save(annotate(load(src, "guide-script", (1140, 806)), [
        (26, (748, 6, 928, 51), (716, 28)),
        (27, (930, 6, 1129, 51), (1014, -10)),
        (28, (23, 107, 262, 219), (296, 136)),
        (29, (23, 225, 426, 363), (460, 252)),
        (30, (850, 63, 1131, 121), (825, 94)),
        (31, (79, 757, 151, 800), (178, 779)),
        (32, (993, 757, 1130, 800), (1043, 818))
    ]), guide / "script.webp")
    save(annotate(load(src, "guide-native", (1140, 806)), [
        (33, (840, 6, 928, 51), (880, -10)),
        (34, (23, 169, 272, 218), (302, 196)),
        (35, (23, 294, 559, 406), (594, 337)),
        (36, (23, 442, 425, 553), (461, 489))
    ]), guide / "native.webp")
    save(annotate(load(src, "export", (475, 389)), [
        (37, (20, 53, 454, 155), (-6, 74)),
        (38, (20, 159, 454, 235), (-6, 178)),
        (39, (191, 329, 323, 376), (158, 352))
    ]), guide / "export.webp")
    save(annotate(stage("studio-sfw"), [
        (40, (1133, 5, 1187, 45), (1161, -10)),
        (41, (991, 55, 1185, 96), (963, 77)),
        (42, (240, 98, 398, 132), (214, 112)),
        (43, (400, 98, 482, 132), (512, 115)),
        (44, (241, 134, 674, 431), (707, 166)),
        (45, (988, 98, 1185, 132), (959, 117)),
        (46, (240, 588, 1185, 749), (911, 566)),
        (47, (1200, 58, 1473, 100), (1380, 118)),
        (48, (240, 754, 1185, 887), (936, 907)),
        (49, (1357, 5, 1472, 45), (1416, -10)),
        (50, (1078, 5, 1131, 45), (1104, -10))
    ], dark=True), guide / "sfw.webp")
    save(annotate(load(src, "equipment", (530, 397)), [
        (58, (19, 19, 195, 65), (224, 41)),
        (59, (19, 66, 474, 219), (497, 119)),
        (60, (249, 338, 382, 383), (219, 360))
    ]), guide / "equipment.webp")
    save(annotate(load(src, "compatibility", (525, 482), [(24, 58, 343, 80)]), [
        (61, (20, 17, 502, 87), (-6, 38)),
        (62, (20, 95, 501, 177), (-6, 129)),
        (63, (20, 180, 501, 355), (-6, 249))
    ]), guide / "compatibility.webp")

def converter(src, dest):
    guide = dest / "guide"

    def snapshot(file):
        return load(src, file, (1450, 906), [(51, 72, 404, 88), (51, 89, 404, 103)])

    workspace = load(src, "workspace-parse", (1450, 906), [
        (384, 84, 806, 103), (384, 124, 806, 142),
        (386, 788, 777, 805), (394, 821, 784, 837)
    ])
    save(annotate(workspace, [
        (1, (113, 8, 511, 54), (545, 31)),
        (2, (307, 67, 1440, 198), (281, 127)),
        (3, (316, 219, 676, 430), (712, 307)),
        (4, (307, 744, 986, 871), (1017, 793)),
    ]), dest / "workspace.png")
    save(annotate(snapshot("hell"), [
        (1, (215, 8, 315, 54), (264, -9)),
        (2, (5, 510, 289, 541), (-10, 524)),
        (3, (318, 141, 449, 181), (483, 161)),
        (4, (319, 545, 805, 866), (589, 528)),
        (5, (677, 141, 803, 181), (645, 161)),
        (6, (818, 142, 1441, 237), (1170, 266)),
        (7, (6, 644, 300, 872), (260, 625)),
        (8, (1265, 74, 1441, 120), (1233, 97))
    ]), dest / "hell-script.png")
    enemies = snapshot("hell-enemies").crop((306, 134, 814, 876))
    save(annotate(enemies, [
        (9, (65, 7, 141, 48), (177, 27)),
        (10, (11, 57, 494, 400), (-9, 107)),
        (11, (11, 406, 494, 676), (-9, 479))
    ]), guide / "hell-enemies.webp")
    pseudo = load(src, "bin-editor", (1080, 780))
    save(annotate(pseudo, [
        (1, (9, 7, 229, 51), (258, 27)),
        (2, (9, 53, 155, 95), (-10, 73)),
        (3, (157, 53, 1071, 95), (556, 122)),
        (4, (8, 178, 341, 201), (375, 192)),
        (5, (876, 5, 1071, 51), (846, 28)),
        (6, (8, 744, 1072, 777), (762, 721))
    ]), guide / "bin-editor.webp")
    save(pseudo, dest / "script-pseudo.png")
    save(load(src, "bin-asm", (1080, 780)), dest / "script-asm.png")


def comparisons(before_ui, before_editor, after_ui, after_editor, dest):
    for name in ("studio", "studio-sfw", "high-level", "low-level"):
        save(pair(load(before_ui, name), load(after_ui, name)), dest / (name + ".webp"))
    for name, old, new in [
        ("workspace-loaded", [(25, 77, 285, 96), (512, 88, 774, 107), (512, 127, 774, 145),
                              (515, 766, 774, 785)],
         [(414, 86, 666, 102), (414, 127, 666, 143), (418, 861, 642, 878)]),
        ("hell-loaded", [(51, 80, 310, 101), (51, 108, 310, 126)],
         [(50, 72, 288, 88), (50, 89, 288, 103)]),
        ("bin-pseudo", [], []), ("bin-asm", [], [])
    ]:
        save(pair(load(before_editor, name, masks=old), load(after_editor, name, masks=new)),
             dest / (name + ".webp"))


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    for key in ("studio", "converter", "before-ui", "before-editor", "after-ui", "after-editor", "out"):
        cli.add_argument("--" + key, type=Path, required=True)
    opt = cli.parse_args()
    base = ROOT / "target"
    if base.resolve() != base or not all(path.resolve().is_relative_to(base) for path in vars(opt).values()):
        raise ValueError("Only test snapshots inside target/ are accepted")
    opt.out.mkdir(parents=True)
    studio(opt.studio, opt.out)
    converter(opt.converter, opt.out)
    comparisons(opt.before_ui, opt.before_editor, opt.after_ui, opt.after_editor, opt.out / "performance")
