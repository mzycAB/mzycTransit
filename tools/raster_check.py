"""按 MC 方块模型语义把 r2 灯面栅格化：验证人形/读秒到底落在哪一个灯格。

- 只画 north 面（我们的薄片都只有 north 面）
- 视点在 -z 侧，x 向右、y 向上；模型坐标 y 向上
- 画家算法：z 大的先画（远），z 小的后画（近）
"""
import json
import os
import sys

from PIL import Image, ImageDraw

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ASSETS = os.path.join(ROOT, "src", "main", "resources", "assets", "mzyctransit")
TEX = os.path.join(ASSETS, "textures", "block")
MODELS = os.path.join(ASSETS, "models", "block")

S = 16  # 每单位像素


def load_model(path):
    with open(path, encoding="utf-8") as handle:
        model = json.load(handle)
    parent = model.get("parent")
    if parent and parent.startswith("mzyctransit:"):
        base = load_model(os.path.join(MODELS, parent.split(":", 1)[1] + ".json"))
        textures = dict(base.get("textures", {}))
        textures.update(model.get("textures", {}))
        elements = base.get("elements", []) if not model.get("elements") else model["elements"]
        return {"textures": textures, "elements": elements}
    return model


def resolve_texture(name, textures):
    if name.startswith("#"):
        return textures[name[1:]]
    return name


def render(parts, out):
    img = Image.new("RGB", (16 * S, 16 * S), (150, 150, 150))
    draw = ImageDraw.Draw(img)
    faces = []
    for model_path, state_y in parts:
        model = load_model(model_path)
        textures = model.get("textures", {})
        for element in model.get("elements", []):
            face = element.get("faces", {}).get("north")
            if face is None:
                continue
            x0, y0, z0 = element["from"]
            x1, y1, z1 = element["to"]
            # 绕方块中心做 y 轴旋转（MC blockstate 的 y 值：顺时针，north=0）
            if state_y == 90:
                x0, x1, z0, z1 = 16 - z1, 16 - z0, x0, x1
            elif state_y == 180:
                x0, x1, z0, z1 = 16 - x1, 16 - x0, 16 - z1, 16 - z0
            elif state_y == 270:
                x0, x1, z0, z1 = z0, z1, 16 - x1, 16 - x0
            texture = resolve_texture(face["texture"], textures)
            faces.append((z0, x0, y0, x1, y1, texture, face.get("uv", [0, 0, 16, 16])))
    faces.sort(key=lambda f: -f[0])
    for z0, x0, y0, x1, y1, texture, uv in faces:
        tex_path = os.path.join(TEX, texture.split(":", 1)[1].split("/")[-1] + ".png")
        if not os.path.exists(tex_path):
            tex_path = os.path.join(ROOT, "src", "main", "resources", "assets", "mzyctransit",
                                    "textures", "block", texture.split(":", 1)[1].split("/")[-1] + ".png")
        tex = Image.open(tex_path).convert("RGBA")
        tw, th = tex.size
        # 灯面朝北时玩家眼里 x 越大越靠左，所以屏幕上要按 x 镜像过来画
        sx0, sx1 = int((16 - x1) * S), int((16 - x0) * S)
        sy0, sy1 = int((16 - y1) * S), int((16 - y0) * S)
        box = img.crop((sx0, sy0, sx1, sy1))
        if box.width <= 0 or box.height <= 0:
            continue
        region = tex.crop((int(uv[0] / 16 * tw), int(uv[1] / 16 * th),
                           int(uv[2] / 16 * tw), int(uv[3] / 16 * th)))
        region = region.resize(box.size, Image.LANCZOS)
        box.paste(region, (0, 0), region)
        img.paste(box, (sx0, sy0))
    img = img.resize((img.width * 2, img.height * 2), Image.NEAREST)
    img.save(out)
    return img


def main():
    base = os.path.join(MODELS, "traffic_light_r2.json")
    lucas = [
        ("red", [("lamp_red", 0)]),
        ("green", [("lamp_green", 0)]),
        ("count15", [("count_15", 0)]),
        ("count03", [("count_03", 0)]),
        ("dark03", [("seg_03", 0)]),
    ]
    panels = []
    for name, layers in lucas:
        parts = [(base, 0)]
        for model, rot in layers:
            parts.append((os.path.join(MODELS, "r2_display", model + ".json"), rot))
        panels.append(render(parts, os.path.join(ROOT, "preview_" + name + ".png")))
    gap = 10
    sheet = Image.new("RGB", (len(panels) * 16 * S * 2 + (len(panels) - 1) * gap, 16 * S * 2), (255, 255, 255))
    x = 0
    for panel in panels:
        sheet.paste(panel, (x, 0))
        x += panel.width + gap
    sheet.save(os.path.join(ROOT, "r2_raster_check.png"))
    print("saved r2_raster_check.png", sheet.size)


if __name__ == "__main__":
    main()
