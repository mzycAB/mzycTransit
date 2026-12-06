"""临时预览：把显示层贴图按方块前视（north 面）拼成实际看到的样子，供人工核对。"""
import json
import os

from PIL import Image, ImageDraw

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ASSETS = os.path.join(ROOT, "src", "main", "resources", "assets", "mzyctransit")
TEX = os.path.join(ASSETS, "textures", "block")

S = 12  # 每单位像素
CELLS = {"upper": (5, 10), "lower": (5, 2)}  # 左下角
W, H = 6, 4

SEGMENTS = {
    "0": "abcdef", "1": "bc", "2": "abged", "3": "abgcd", "4": "fgbc",
    "5": "afgcd", "6": "afgecd", "7": "abc", "8": "abcdefg", "9": "abcfgd",
}
TENS = (7.45, 8.80)
ONES = (9.20, 10.55)
Y0, Y1, THICK = 2.45, 5.65, 0.24


def shell():
    img = Image.new("RGB", (16 * S, 16 * S), (150, 150, 150))
    d = ImageDraw.Draw(img)
    d.rounded_rectangle([3.6 * S, 0.4 * S, 12.4 * S, 15.6 * S], radius=1.2 * S, fill=(48, 48, 48))
    d.rounded_rectangle([4.4 * S, 1.0 * S, 11.6 * S, 7.4 * S], radius=0.8 * S, fill=(13, 13, 13))
    d.rounded_rectangle([4.4 * S, 8.6 * S, 11.6 * S, 15.0 * S], radius=0.8 * S, fill=(13, 13, 13))
    return img


def paste_cell(img, texture, cell):
    x, y = CELLS[cell]
    tex = Image.open(os.path.join(TEX, texture + ".png")).convert("RGBA")
    tex = tex.resize((W * S, H * S), Image.LANCZOS)
    img.paste(tex, (int(x * S), int((16 - y - H) * S)), tex)


def draw_digits(img, number):
    d = ImageDraw.Draw(img)
    for box, value in ((TENS, number // 10), (ONES, number % 10)):
        x0, x1 = box
        y0, y1 = Y0, Y1
        mid = (y0 + y1) / 2.0
        t = THICK
        rects = {
            "a": (x0 + t, y1 - t, x1 - t, y1), "b": (x1 - t, mid, x1, y1 - t),
            "c": (x1 - t, y0 + t, x1, mid), "d": (x0 + t, y0, x1 - t, y0 + t),
            "e": (x0, y0 + t, x0 + t, mid), "f": (x0, mid, x0 + t, y1 - t),
            "g": (x0 + t, mid - t / 2.0, x1 - t, mid + t / 2.0),
        }
        for key in SEGMENTS[str(value)]:
            rx0, ry0, rx1, ry1 = rects[key]
            d.rectangle([rx0 * S, (16 - ry1) * S, rx1 * S, (16 - ry0) * S], fill=(255, 194, 30))


def frame(titled, texture_upper, texture_lower, digits=None):
    img = shell()
    paste_cell(img, texture_upper, "upper")
    paste_cell(img, texture_lower, "lower")
    if digits is not None:
        draw_digits(img, digits)
    return img


def main():
    panels = [
        frame("red", "r2_ped_red", "r2_ped_off"),
        frame("green", "r2_ped_off", "r2_ped_green"),
        frame("green15", "r2_ped_off", "r2_ped_green_c", 15),
        frame("green03", "r2_ped_off", "r2_ped_green_c", 3),
    ]
    gap = 12
    sheet = Image.new("RGB", (len(panels) * 16 * S + (len(panels) - 1) * gap, 16 * S), (255, 255, 255))
    for i, panel in enumerate(panels):
        sheet.paste(panel, (i * (16 * S + gap), 0))
    sheet = sheet.resize((sheet.width * 2, sheet.height * 2), Image.NEAREST)
    sheet.save(os.path.join(ROOT, "r2_ped_final_preview.png"))
    print("saved r2_ped_final_preview.png", sheet.size)


if __name__ == "__main__":
    main()
