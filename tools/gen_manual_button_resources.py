"""把「按钮建模预览」里的 3 个模型转成模组资源（一次性脚本，可重复执行）。

预览目录里的墙装模型是“背板在 z=0、往 +z 出”——那只是给渲染看的朝向；
模组里方块模型必须按 north 朝上（正面朝 -z），所以墙装版在 z 轴做一次镜像。

用法：python tools/gen_manual_button_resources.py
"""
import json
import os
import re
import shutil

PREVIEW = r"C:\Users\user\Desktop\5\按钮建模预览"
ROOT = r"C:\Users\user\Desktop\5\mzycTransit-1.20.4"
ASSETS = os.path.join(ROOT, "src", "main", "resources", "assets", "mzyctransit")
BLOCK_MODELS = os.path.join(ASSETS, "models", "block")
ITEM_MODELS = os.path.join(ASSETS, "models", "item")
BLOCKSTATES = os.path.join(ASSETS, "blockstates")
TEXTURES = os.path.join(ASSETS, "textures", "block")

# 预览文件 -> 模组里的方块名（墙装版需要镜像 z）
SOURCES = [
    ("button_on_block.json", "manual_button", True),
    ("button_on_block_pressed.json", "manual_button_pressed", True),
    ("button_pole_thick.json", "manual_button_pole_thick", False),
    ("button_pole_thick_pressed.json", "manual_button_pole_thick_pressed", False),
    ("button_pole_thin.json", "manual_button_pole_thin", False),
    ("button_pole_thin_pressed.json", "manual_button_pole_thin_pressed", False),
]

FACINGS = ["north", "east", "south", "west"]
ROT = {"north": 0, "east": 90, "south": 180, "west": 270}


def convert(model, mirror_z):
    out = {
        "credit": "Crab Mzyc Transit - 手动红绿灯按钮",
        "texture_size": model.get("texture_size", [16, 16]),
        "textures": model["textures"],
        "ambientocclusion": False,
        "elements": [],
    }
    for el in model["elements"]:
        x0, y0, z0 = el["from"]
        x1, y1, z1 = el["to"]
        if mirror_z:
            z0, z1 = 16 - z1, 16 - z0
        new = {
            "from": [round(x0, 4), round(y0, 4), round(z0, 4)],
            "to": [round(x1, 4), round(y1, 4), round(z1, 4)],
            "faces": el["faces"],
        }
        if "rotation" in el:
            new["rotation"] = el["rotation"]
        out["elements"].append(new)
    return out


def blockstate(name, pressed_variant):
    variants = {}
    for facing in FACINGS:
        for pressed in (False, True):
            model = ("mzyctransit:block/" + (name + "_pressed" if pressed else name))
            entry = {"model": model}
            if ROT[facing]:
                entry["y"] = ROT[facing]
            variants["facing=%s,pressed=%s" % (facing, "true" if pressed else "false")] = entry
    return {"variants": variants}


def compact(text):
    """把 json.dumps(indent) 拆成多行的数字数组压回一行：[6, 0, 7] 这样。"""
    return re.sub(r"\[\s*\n\s*(-?[\d.eE,+\-\s]+?)\s*\n\s*\]",

                  lambda m: "[" + ", ".join(v.strip() for v in m.group(1).split(",")) + "]",
                  text)


def write_json(path, data, indent="\t"):
    with open(path, "w", encoding="utf-8") as f:
        f.write(compact(json.dumps(data, ensure_ascii=False, indent=indent)) + "\n")


for source, name, mirror in SOURCES:
    with open(os.path.join(PREVIEW, "models", source), encoding="utf-8") as f:
        model = json.load(f)
    write_json(os.path.join(BLOCK_MODELS, name + ".json"), convert(model, mirror))

PAIRS = [("manual_button", "manual_button_pressed"),
         ("manual_button_pole_thick", "manual_button_pole_thick_pressed"),
         ("manual_button_pole_thin", "manual_button_pole_thin_pressed")]
for base, pressed in PAIRS:
    write_json(os.path.join(BLOCKSTATES, base + ".json"), blockstate(base, pressed))
    write_json(os.path.join(ITEM_MODELS, base + ".json"), {"parent": "mzyctransit:block/" + base})

for tex in ("button_gray", "button_black", "button_silver", "button_darkgray"):
    shutil.copyfile(os.path.join(PREVIEW, "textures", tex + ".png"),
                    os.path.join(TEXTURES, tex + ".png"))

print("manual button resources written")
