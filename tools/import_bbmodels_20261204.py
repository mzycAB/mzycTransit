# -*- coding: utf-8 -*-
"""导入 授权模型20261204\\jinzai_traffic_light_c5.bbmodel（黄色红绿灯）。

规则与 tools/import_bbmodels*.ps1 一致：
  - bbmodel 内嵌贴图 → assets/mzyctransit/textures/block/traffic_light_c5.png
  - 生成 models/block、models/item、blockstates（facing 四向）
  - 按每个 cube 元素（含 element rotation 的 8 角包围盒）算碰撞箱，不裁剪到 0..16，
    结果写到 tools/_c5_shapes.txt，由人工插进 ModelShapes.java
  - 单个元素只写一个旋转轴（z > x > y，与现有素材一致）

用法：python tools/import_bbmodels_20261204.py
"""
import base64
import json
import os

SRC = r"C:\Users\user\Desktop\5\授权模型20261204"
ROOT = r"C:\Users\user\Desktop\5\mzycTransit-1.20.4"
ASSETS = os.path.join(ROOT, "src", "main", "resources", "assets", "mzyctransit")

MODEL_ID = "traffic_light_c5"
SOURCE_STEM = "jinzai_traffic_light_c5"

DIRS = ("north", "east", "south", "west", "up", "down")


def fmt(value):
    r = round(float(value), 4)
    if abs(r - round(r)) < 1e-7:
        return str(int(round(r)))
    return ("%.4f" % r).rstrip("0").rstrip(".")


def fmt_arr(values):
    return "[" + ", ".join(fmt(v) for v in values) + "]"


def element_box(el):
    """元素旋转后的 8 角包围盒（像素坐标，未裁剪）。"""
    rot = el.get("rotation") or [0, 0, 0]
    rx, ry, rz = (float(rot[0]), float(rot[1]), float(rot[2]))
    ox, oy, oz = (float(v) for v in el["origin"])
    xs, ys, zs = [], [], []
    for x in (float(el["from"][0]), float(el["to"][0])):
        for y in (float(el["from"][1]), float(el["to"][1])):
            for z in (float(el["from"][2]), float(el["to"][2])):
                px, py, pz = x, y, z
                if rx:
                    a = 3.141592653589793 * rx / 180.0
                    dy, dz = py - oy, pz - oz
                    import math
                    py = oy + dy * math.cos(a) - dz * math.sin(a)
                    pz = oz + dy * math.sin(a) + dz * math.cos(a)
                if ry:
                    a = 3.141592653589793 * ry / 180.0
                    dz, dx = pz - oz, px - ox
                    import math
                    pz = oz + dz * math.cos(a) - dx * math.sin(a)
                    px = ox + dz * math.sin(a) + dx * math.cos(a)
                if rz:
                    a = 3.141592653589793 * rz / 180.0
                    dx, dy = px - ox, py - oy
                    import math
                    px = ox + dx * math.cos(a) - dy * math.sin(a)
                    py = oy + dx * math.sin(a) + dy * math.cos(a)
                xs.append(px)
                ys.append(py)
                zs.append(pz)
    return [min(xs), min(ys), min(zs), max(xs), max(ys), max(zs)]


def main():
    with open(os.path.join(SRC, SOURCE_STEM + ".bbmodel"), "r", encoding="utf-8") as f:
        bb = json.load(f)
    texture = bb["textures"][0]
    tw = float(texture.get("width") or bb["resolution"]["width"])
    th = float(texture.get("height") or bb["resolution"]["height"])

    # 1) 贴图
    tex_path = os.path.join(ASSETS, "textures", "block", MODEL_ID + ".png")
    source = texture.get("source")
    if source:
        raw = base64.b64decode(source.split(",", 1)[1])
        with open(tex_path, "wb") as f:
            f.write(raw)
    else:
        with open(os.path.join(SRC, SOURCE_STEM + ".png"), "rb") as src, open(tex_path, "wb") as dst:
            dst.write(src.read())

    # 2) 方块模型
    elements = []
    boxes = []
    seen = set()
    dropped = 0
    for el in bb["elements"]:
        if el.get("export") is False:
            continue
        box = element_box(el)
        if (box[3] - box[0]) > 0.0009 and (box[4] - box[1]) > 0.0009 and (box[5] - box[2]) > 0.0009:
            key = " ".join(fmt(v) for v in box)
            if key not in seen:
                seen.add(key)
                boxes.append(box)
        else:
            dropped += 1

        faces = []
        for direction in DIRS:
            face = (el.get("faces") or {}).get(direction)
            if not face or face.get("texture") is None:
                continue
            u1, v1, u2, v2 = face["uv"]
            uv = [u1 * 16.0 / tw, v1 * 16.0 / th, u2 * 16.0 / tw, v2 * 16.0 / th]
            faces.append('"%s": {"uv": %s, "texture": "#0"}' % (direction, fmt_arr(uv)))
        if not faces:
            continue

        entry = ["{"]
        entry.append('\t"from": %s,' % fmt_arr(el["from"]))
        entry.append('\t"to": %s,' % fmt_arr(el["to"]))
        rot = el.get("rotation") or [0, 0, 0]
        if any(float(v) for v in rot):
            axis, angle = "y", float(rot[1])
            if float(rot[0]):
                axis, angle = "x", float(rot[0])
            if float(rot[2]):
                axis, angle = "z", float(rot[2])
            entry.append('\t"rotation": {"origin": %s, "axis": "%s", "angle": %s, "rescale": false},'
                         % (fmt_arr(el["origin"]), axis, fmt(angle)))
        entry.append('\t"faces": {')
        entry.append(",\n".join("\t\t" + face for face in faces))
        entry.append("\t}")
        entry.append("}")
        elements.append("\n".join(entry))

    model = {
        "parent": "minecraft:block/block",
        "textures": {
            "0": "mzyctransit:block/" + MODEL_ID,
            "particle": "mzyctransit:block/" + MODEL_ID,
        },
    }
    if bb.get("display"):
        model["display"] = bb["display"]

    lines = ["{", '\t"parent": "minecraft:block/block",', '\t"textures": {',
             '\t\t"0": "mzyctransit:block/%s",' % MODEL_ID,
             '\t\t"particle": "mzyctransit:block/%s"' % MODEL_ID, "\t},"]
    if bb.get("display"):
        lines.append('\t"display": ' + json.dumps(bb["display"], ensure_ascii=False, separators=(",", ":")) + ",")
    lines.append('\t"elements": [')
    lines.append(",\n".join(elements))
    lines.append("\t]")
    lines.append("}")
    with open(os.path.join(ASSETS, "models", "block", MODEL_ID + ".json"), "w", encoding="utf-8") as f:
        f.write("\n".join(lines) + "\n")

    # 3) 物品模型
    with open(os.path.join(ASSETS, "models", "item", MODEL_ID + ".json"), "w", encoding="utf-8") as f:
        f.write('{\n\t"parent": "mzyctransit:block/%s"\n}\n' % MODEL_ID)

    # 4) blockstate（facing 四向）
    variant = ['{', '\t"variants": {']
    for index, direction in enumerate(("north", "east", "south", "west")):
        comma = "," if index < 3 else ""
        rotate = "" if index == 0 else ', "y": %d' % (index * 90)
        variant.append('\t\t"facing=%s": {"model": "mzyctransit:block/%s"%s}%s'
                       % (direction, MODEL_ID, rotate, comma))
    variant.append("\t}")
    variant.append("}")
    with open(os.path.join(ASSETS, "blockstates", MODEL_ID + ".json"), "w", encoding="utf-8") as f:
        f.write("\n".join(variant) + "\n")

    # 5) 碰撞箱（供 ModelShapes.java）
    out = ["\t/** 黄色红绿灯（%s.bbmodel） */" % SOURCE_STEM,
           "\tpublic static final double[][] TRAFFIC_LIGHT_C5 = {"]
    for box in boxes:
        out.append("\t\t{" + ", ".join(fmt(v) for v in box) + "},")
    out.append("\t};")
    with open(os.path.join(ROOT, "tools", "_c5_shapes.txt"), "w", encoding="utf-8") as f:
        f.write("\n".join(out) + "\n")

    print("elements=%d dropped=%d boxes=%d" % (len(elements), dropped, len(boxes)))
    print("bounds", [fmt(v) for v in (
        min(b[0] for b in boxes), min(b[1] for b in boxes), min(b[2] for b in boxes),
        max(b[3] for b in boxes), max(b[4] for b in boxes), max(b[5] for b in boxes))])


if __name__ == "__main__":
    main()
