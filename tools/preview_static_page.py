#!/usr/bin/env python3
"""预览配置界面第 7 页（常亮红绿灯）的排布：6 列灯型 × 3 行颜色。

只复刻画法，不改任何资源：图标像素直接读
src/client/java/.../UniversalLightScreen.java 里的字符串常量，
再按界面里的 scale 放大，用来核对「上红 / 中黄 / 下绿」和列顺序。
"""

import re
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parent.parent
SCREEN = ROOT / "src/client/java/com/mzycab/mzyctransit/client/UniversalLightScreen.java"

TILE = 26
GAP = 10
SCALE = 8
ROWS = ["红", "黄", "绿"]
ROW_COLOURS = [(255, 90, 90), (255, 194, 30), (53, 208, 74)]
VARIANTS = ["掉头", "左转", "圆圈直行", "右转"]


def string_array(text, name):
    start = text.index(name + " = {")
    end = text.index("};", start)
    return [row for row in re.findall(r'"([.#]+)"', text[start:end])]


def ring(size, outer, inner):
    centre = (size - 1) / 2.0
    sprite = []
    for row in range(size):
        line = ""
        for column in range(size):
            distance = ((row - centre) ** 2 + (column - centre) ** 2) ** 0.5
            line += "#" if inner <= distance <= outer else "."
        sprite.append(line)
    return sprite


def bar(size, from_row, to_row, from_column, to_column):
    sprite = []
    for row in range(size):
        line = ""
        for column in range(size):
            filled = from_row <= row < to_row and from_column <= column < to_column
            line += "#" if filled else "."
        sprite.append(line)
    return sprite


def rotate_cw(sprite):
    return ["".join(sprite[len(sprite) - 1 - column][row] for column in range(len(sprite)))
            for row in range(len(sprite[0]))]


def mirror_x(sprite):
    return [row[::-1] for row in sprite]


def main():
    text = SCREEN.read_text(encoding="utf-8")
    big_left = string_array(text, "BIG_LEFT")
    big_uturn = string_array(text, "BIG_UTURN")

    sprites = {
        "左转": big_left,
        "圆圈直行": ring(21, 9.5, 7.6),
        "箭头直行": rotate_cw(big_left),
        "电车直行": bar(21, 4, 17, 9, 12),
        "右转": mirror_x(big_left),
        "掉头": big_uturn,
    }

    columns, rows = len(VARIANTS), len(ROWS)
    width = (TILE * columns + GAP * (columns - 1)) * SCALE + 40
    height = (TILE * rows + GAP * (rows - 1)) * SCALE + 100
    image = Image.new("RGB", (width, height), (32, 32, 32))
    draw = ImageDraw.Draw(image)

    font = None
    for candidate in (r"C:\Windows\Fonts\msyh.ttc", r"C:\Windows\Fonts\simhei.ttf"):
        if Path(candidate).exists():
            font = ImageFont.truetype(candidate, 28)
            break

    draw.text((20, 14), "相位7（上红 / 中黄 / 下绿）", font=font,
              fill=(255, 255, 255))

    left = 20
    top = 60
    for row, (row_name, colour) in enumerate(zip(ROWS, ROW_COLOURS)):
        for column, variant in enumerate(VARIANTS):
            x = left + column * (TILE + GAP) * SCALE
            y = top + row * (TILE + GAP) * SCALE
            draw.rectangle([x, y, x + TILE * SCALE - 1, y + TILE * SCALE - 1],
                           outline=(180, 180, 180))
            sprite = sprites[variant]
            sprite_height = len(sprite)
            sprite_width = len(sprite[0])
            origin_x = x + (TILE - sprite_width) // 2 * SCALE
            origin_y = y + (TILE - sprite_height) // 2 * SCALE
            for sprite_row, pixels in enumerate(sprite):
                for sprite_column, pixel in enumerate(pixels):
                    if pixel == "#":
                        px = origin_x + sprite_column * SCALE
                        py = origin_y + sprite_row * SCALE
                        draw.rectangle([px, py, px + SCALE - 1, py + SCALE - 1], fill=colour)

    out = ROOT.parent / "static_page_preview.png"
    image.save(out)
    print(out)


if __name__ == "__main__":
    main()
