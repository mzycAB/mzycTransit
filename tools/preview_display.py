"""把 display 目录里的模型按灯面投影成 PNG，检查形状与位置。"""
import json
import math
import sys
from pathlib import Path

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parent.parent
MODELS = ROOT / "src/main/resources/assets/mzyctransit/models/block/display"

SCALE = 32
SIZE = 16 * SCALE
CENTER = SIZE // 2


def px(x, y):
    # 灯面朝 -z，观察者从 -z 侧看时 +x 在左手边，这里按玩家视角镜像 x
    return (CENTER - (x - 8) * SCALE, CENTER - y * SCALE)


def rot(p, origin, deg):
    a = math.radians(deg)
    dx, dy = p[0] - origin[0], p[1] - origin[1]
    return (origin[0] + dx * math.cos(a) - dy * math.sin(a),
            origin[1] + dx * math.sin(a) + dy * math.cos(a))


def corners(el):
    x0, y0 = el["from"][0], el["from"][1]
    x1, y1 = el["to"][0], el["to"][1]
    pts = [(x0, y0), (x1, y0), (x1, y1), (x0, y1)]
    r = el.get("rotation")
    if r:
        pts = [rot(p, r["origin"], r["angle"]) for p in pts]
    return [px(*p) for p in pts]


def draw(names, out):
    img = Image.new("RGB", (SIZE * len(names), SIZE), (24, 24, 24))
    d = ImageDraw.Draw(img)
    for i, name in enumerate(names):
        dx = i * SIZE
        model = json.loads((MODELS / f"{name}.json").read_text(encoding="utf-8"))
        # 灯镜参考圆：三个灯位都画
        for cy in (0, 8, 16):
            a = px(-2.7768, cy + 2.7768)
            b = px(2.7768, cy - 2.7768)
            d.ellipse([min(a[0], b[0]), min(a[1], b[1]), max(a[0], b[0]), max(a[1], b[1])],
                      outline=(60, 60, 60))
        for el in model["elements"]:
            pts = [(x + dx, y) for x, y in corners(el)]
            d.polygon(pts, fill=(120, 230, 120))
        d.line([(dx + CENTER - 96, CENTER), (dx + CENTER + 96, CENTER)], fill=(0, 0, 0))
    img.save(out)


if __name__ == "__main__":
    draw(sys.argv[1].split(","), sys.argv[2])
    print("ok")
