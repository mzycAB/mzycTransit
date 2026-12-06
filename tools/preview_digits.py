"""把全部数码管模型排成一张对照图，检查数字形状与段位置。"""
import json
import math
from pathlib import Path

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parent.parent
MODELS = ROOT / "src/main/resources/assets/mzyctransit/models/block"

CELL = 130          # 每格像素
COLS = 5
SCALE = 20          # 每模型单位像素
X0, X1 = 5.0, 11.0
Y0, Y1 = 5.2, 10.9


def px(x, y):
    return ((x - X0) * SCALE, (Y1 - y) * SCALE)


def main():
    files = sorted(MODELS.glob("traffic_light_c3_digit_*.json"))
    rows = (len(files) + COLS - 1) // COLS
    width = COLS * CELL
    height = rows * CELL
    img = Image.new("RGB", (width, height), (18, 18, 18))
    d = ImageDraw.Draw(img)
    for index, path in enumerate(files):
        ox = (index % COLS) * CELL
        oy = (index // COLS) * CELL
        data = json.loads(path.read_text(encoding="utf-8"))
        for el in data["elements"]:
            if el.get("rotation"):
                continue
            x0, y0 = px(el["from"][0], el["from"][1])
            x1, y1 = px(el["to"][0], el["to"][1])
            d.rectangle([min(x0, x1) + ox + 10, min(y0, y1) + oy + 10,
                         max(x0, x1) + ox + 10, max(y0, y1) + oy + 10], fill=(90, 230, 110))
        d.rectangle([ox, oy, ox + CELL - 1, oy + CELL - 1], outline=(60, 60, 60))
        d.text((ox + 4, oy + 2), path.stem.replace("traffic_light_c3_digit_", ""), fill=(200, 200, 200))
    img.save("preview_digits.png")
    print(len(files))


if __name__ == "__main__":
    main()
