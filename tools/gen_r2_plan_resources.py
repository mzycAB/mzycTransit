"""生成人行红绿灯的显示层资源（贴图 / 模型 / 方块状态 / 物品模型）。

- 灯格人形：红灯站立人、绿灯行走人（左侧手脚抬起约 30 度）。
  不读秒时人形**居中**占满灯格；绿灯读秒期间换一张“靠左缩窄”的人形，给右侧黄色数字让位。
- 读秒：黄色七段数码，几何由本脚本生成（15..01，两位），固定在下方绿灯格右侧
- 只影响显示层（r2_display），不改动外壳模型与贴图
"""
import json
import math
import os

from PIL import Image, ImageDraw

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ASSETS = os.path.join(ROOT, "src", "main", "resources", "assets", "mzyctransit")
TEX = os.path.join(ASSETS, "textures", "block")
MODELS = os.path.join(ASSETS, "models", "block", "r2_display")
STATES = os.path.join(ASSETS, "blockstates")
ITEM_MODELS = os.path.join(ASSETS, "models", "item")

CELL_W, CELL_H = 96, 64          # 一格的贴图尺寸（6x4 单位 → 16 px/单位）
SS = 4                            # 超采样倍数
BG = (18, 18, 18, 255)
RED = (226, 58, 58, 255)
GREEN = (53, 208, 74, 255)
YELLOW = (255, 194, 30, 255)

UPPER_FROM = [5, 10, 12.94]
LOWER_FROM = [5, 2, 12.94]

# 人形占的像素框（96x64 空间）：不读秒时居中，读秒时缩到左边。
CENTER_BOX = (31, 3, 65, 61)
LEFT_BOX = (6, 8, 34, 58)


def draw_person(color, walking, box):
    """在 96x64 的灯格图里按给定像素框画人形，返回整格图（深色底 + 人形）。"""
    x0, y0, x1, y1 = box
    width, height = float(x1 - x0), float(y1 - y0)

    s = SS
    img = Image.new("RGBA", (CELL_W * s, CELL_H * s), (0, 0, 0, 0))
    draw = ImageDraw.Draw(img)

    def px(u, v):
        return ((x0 + u * width) * s, (y0 + v * height) * s)

    def ellipse(u, v, ru, rv):
        cx, cy = px(u, v)
        draw.ellipse([cx - ru * s, cy - rv * s, cx + ru * s, cy + rv * s], fill=color)

    def line(u1, v1, u2, v2, thickness):
        a = px(u1, v1)
        b = px(u2, v2)
        draw.line([a, b], fill=color, width=int(thickness * s))
        r = thickness * s / 2.0
        for point in (a, b):
            draw.ellipse([point[0] - r, point[1] - r, point[0] + r, point[1] + r], fill=color)

    # 头（顶部留一点边，直径约总高的 16%）
    head_r = 0.080 * height
    ellipse(0.5, 0.085, head_r, head_r)
    # 躯干：肩宽 0.55、腰宽 0.42
    torso = [px(0.225, 0.17), px(0.775, 0.17), px(0.71, 0.50), px(0.29, 0.50)]
    draw.polygon(torso, fill=color)

    arm = 0.075 * height
    leg = 0.085 * height
    shoulder_l, shoulder_r = (0.24, 0.19), (0.76, 0.19)
    hip_l, hip_r = (0.38, 0.50), (0.62, 0.50)

    if walking:
        # 左侧手臂向前上方伸出约 30 度
        angle = math.radians(30)
        reach = 0.33
        line(shoulder_l[0], shoulder_l[1],
             shoulder_l[0] - reach * math.sin(angle) * height / width,
             shoulder_l[1] + reach * math.cos(angle), arm)
        # 右侧手臂自然下垂
        line(shoulder_r[0], shoulder_r[1], shoulder_r[0] + 0.02, shoulder_r[1] + 0.34, arm)
        # 左腿抬起：大腿前伸，小腿向下
        knee = (hip_l[0] - 0.12, hip_l[1] + 0.10)
        foot = (knee[0] - 0.02, knee[1] + 0.36)
        line(hip_l[0], hip_l[1], knee[0], knee[1], leg)
        line(knee[0], knee[1], foot[0], foot[1], leg)
        # 右腿支撑
        line(hip_r[0], hip_r[1], hip_r[0] + 0.02, hip_r[1] + 0.47, leg)
    else:
        line(shoulder_l[0], shoulder_l[1], shoulder_l[0] - 0.02, shoulder_l[1] + 0.34, arm)
        line(shoulder_r[0], shoulder_r[1], shoulder_r[0] + 0.02, shoulder_r[1] + 0.34, arm)
        line(hip_l[0], hip_l[1], hip_l[0] - 0.03, hip_l[1] + 0.47, leg)
        line(hip_r[0], hip_r[1], hip_r[0] + 0.03, hip_r[1] + 0.47, leg)

    # 行走姿态的抬起手臂会让整体轮廓偏左，这里按实际像素把图形水平居中到灯格中线，
    # 保证看起来人正好在灯格中央。
    bounds = img.getbbox()
    if bounds is not None:
        shift = ((x0 + x1) * s / 2.0) - (bounds[0] + bounds[2]) / 2.0
        centered = Image.new("RGBA", img.size, (0, 0, 0, 0))
        centered.paste(img, (int(round(shift)), 0))
        img = centered

    cell = Image.new("RGBA", (CELL_W * s, CELL_H * s), BG)
    cell.alpha_composite(img)
    return cell.resize((CELL_W, CELL_H), Image.LANCZOS)


SEGMENTS = {
    "0": "abcdef",
    "1": "bc",
    "2": "abged",
    "3": "abgcd",
    "4": "fgbc",
    "5": "afgcd",
    "6": "afgecd",
    "7": "abc",
    "8": "abcdefg",
    "9": "abcfgd",
}


def digit_rects(x0, x1, y0, y1, t):
    mid = (y0 + y1) / 2.0
    return {
        "a": (x0 + t, y1 - t, x1 - t, y1),
        "b": (x1 - t, mid, x1, y1 - t),
        "c": (x1 - t, y0 + t, x1, mid),
        "d": (x0 + t, y0, x1 - t, y0 + t),
        "e": (x0, y0 + t, x0 + t, mid),
        "f": (x0, mid, x0 + t, y1 - t),
        "g": (x0 + t, mid - t / 2.0, x1 - t, mid + t / 2.0),
    }


# 读秒放在**上格**（绿灯时红灯是灭的，上格空着），两位数字居中等宽。
TENS = (6.0, 7.8)
ONES = (8.2, 10.0)
Y0, Y1, THICK = 10.5, 13.5, 0.30


def digit_elements(number, z=12.90):
    """两位黄色数字。

    <p>灯面朝北时，方块模型里 x 越大在玩家眼里越靠左，所以数字几何要按 x 镜像着摆：
    十位放 x 大的那一侧、笔画也镜像，印出来才是正的「15」而不是「51」的反字。
    竖向红绿灯现成的数码管模型就是这么摆的。</p>
    """
    elements = []
    for box, value in ((TENS, number // 10), (ONES, number % 10)):
        rects = digit_rects(box[0], box[1], Y0, Y1, THICK)
        for key in SEGMENTS[str(value)]:
            x_a, y_a, x_b, y_b = rects[key]
            elements.append({
                "from": [round(16 - x_b, 4), round(y_a, 4), z],
                "to": [round(16 - x_a, 4), round(y_b, 4), z],
                "shade": False,
                "faces": {"north": {"uv": [0, 0, 16, 16], "texture": "#seg"}},
            })
    return elements


def write_json(path, data):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8") as handle:
        json.dump(data, handle, ensure_ascii=False, indent=2)


def quad(fr, texture, width=6.0):
    return {
        "from": [fr[0], fr[1], fr[2]],
        "to": [fr[0] + width, fr[1] + 4, fr[2]],
        "shade": False,
        "faces": {"north": {"uv": [0, 0, 16, 16], "texture": texture}},
    }


def lamp_model(upper_texture, lower_texture):
    return {
        "parent": "minecraft:block/block",
        "textures": {
            "red": "mzyctransit:block/r2_ped_red",
            "green": "mzyctransit:block/r2_ped_green",
            "off": "mzyctransit:block/r2_ped_off",
            "particle": "mzyctransit:block/traffic_light_r2",
        },
        "elements": [
            quad(UPPER_FROM, "#" + upper_texture),
            quad(LOWER_FROM, "#" + lower_texture),
        ],
    }


def main():
    draw_person(RED, False, CENTER_BOX).save(os.path.join(TEX, "r2_ped_red.png"))
    draw_person(GREEN, True, CENTER_BOX).save(os.path.join(TEX, "r2_ped_green.png"))
    Image.new("RGBA", (CELL_W, CELL_H), BG).save(os.path.join(TEX, "r2_ped_off.png"))
    Image.new("RGBA", (16, 16), YELLOW).save(os.path.join(TEX, "r2_seg_yellow.png"))

    write_json(os.path.join(MODELS, "lamp_red.json"), lamp_model("red", "off"))
    write_json(os.path.join(MODELS, "lamp_green.json"), lamp_model("off", "green"))
    write_json(os.path.join(MODELS, "lamp_off.json"), lamp_model("off", "off"))

    textures = {
        "seg": "mzyctransit:block/r2_seg_yellow",
        "green": "mzyctransit:block/r2_ped_green",
        "off": "mzyctransit:block/r2_ped_off",
        "particle": "mzyctransit:block/traffic_light_r2",
    }
    for number in range(15, 0, -1):
        # 人形（下格，居中）+ 数字（上格，居中）合并成一层：两者在同一模型里，位置不会各自跑偏
        write_json(os.path.join(MODELS, "count_%02d.json" % number), {
            "parent": "minecraft:block/block",
            "textures": textures,
            "elements": [quad(UPPER_FROM, "#off"), quad(LOWER_FROM, "#green")]
                        + digit_elements(number),
        })
        # 只有数字：绿灯闪“灭”的时候人形熄掉、数字留着
        write_json(os.path.join(MODELS, "seg_%02d.json" % number), {
            "parent": "minecraft:block/block",
            "textures": textures,
            "elements": [quad(UPPER_FROM, "#off")] + digit_elements(number),
        })

    # 旧的一次性模型（只画数字、人形靠左那一套）不再使用，清掉避免留两套概念
    for name in ["lamp_green_c"]:
        stale = os.path.join(MODELS, name + ".json")
        if os.path.exists(stale):
            os.remove(stale)
    for number in range(15, 0, -1):
        stale = os.path.join(MODELS, "digit_%02d.json" % number)
        if os.path.exists(stale):
            os.remove(stale)
    stale_tex = os.path.join(TEX, "r2_ped_green_c.png")
    if os.path.exists(stale_tex):
        os.remove(stale_tex)

    variants = {}
    entries = [("red", "lamp_red"), ("green", "lamp_green"), ("off", "lamp_off")]
    entries += [("c%02d" % n, "count_%02d" % n) for n in range(15, 0, -1)]
    entries += [("d%02d" % n, "seg_%02d" % n) for n in range(15, 0, -1)]
    for state, model in entries:
        for facing, y in (("north", None), ("east", 90), ("south", 180), ("west", 270)):
            entry = {"model": "mzyctransit:block/r2_display/" + model}
            if y is not None:
                entry["y"] = y
            variants["state=%s,facing=%s" % (state, facing)] = entry
    write_json(os.path.join(STATES, "traffic_light_r2_display.json"), {"variants": variants})

    for preset in range(1, 6):
        for axis in ("ns", "ew"):
            name = "traffic_light_r2_p%d_%s" % (preset, axis)
            write_json(os.path.join(STATES, name + ".json"), {"variants": {
                "facing=north": {"model": "mzyctransit:block/traffic_light_r2"},
                "facing=east": {"model": "mzyctransit:block/traffic_light_r2", "y": 90},
                "facing=south": {"model": "mzyctransit:block/traffic_light_r2", "y": 180},
                "facing=west": {"model": "mzyctransit:block/traffic_light_r2", "y": 270},
            }})
            write_json(os.path.join(ITEM_MODELS, name + ".json"),
                       {"parent": "mzyctransit:block/traffic_light_r2"})

    print("人行红绿灯显示层资源已生成")


if __name__ == "__main__":
    main()
