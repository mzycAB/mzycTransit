"""生成掉头箭头与电车直行两套显示资源。

一、掉头箭头（kind = uturn）
    形状与界面上的掉头图标一致：右侧竖直柄、顶部横条、左侧竖条，左下折出一枚朝下的
    V 形箭头（箭头在左、柄在右）。四段直线与两段 45° 旋转翼，线宽 0.8 与左/右转箭头一致；
    三个颜色各自带灯位高度（绿 0、黄 +8、红 +16），与 c3_lens_* 同规则。

二、电车直行（kind = tram）
    按 CJ/T 539—2019《有轨电车信号系统通用技术条件》8.2.5：
    允许通行＝白色竖线，禁止通行＝蓝色横线，通行向禁止过渡＝黄色圆灯（复用 c3_lens_yellow）。
    竖条与横条都不显示倒计时，所以数字态一律映射回纯色薄片。

三、tram 直行灯的方块资源
    三个家族（竖向 / 黄色 / 横向）各 10 道：blockstate 照抄同名圆形版，只换外壳模型；
    物品模型指向外壳；语言键加「电车直行」。

重复执行安全。
"""

import json
import shutil
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parent.parent
ASSETS = ROOT / "src/main/resources/assets/mzyctransit"
BLOCKSTATES = ASSETS / "blockstates"
MODELS = ASSETS / "models"
LANG = ASSETS / "lang"
TEXTURES = ASSETS / "textures/block"

LENS = "mzyctransit:block/traffic_light_c3_lens_"
PARTICLE = "mzyctransit:block/traffic_light_c3"
WHITE = "mzyctransit:block/traffic_light_tram_white"
BLUE = "mzyctransit:block/traffic_light_tram_blue"

FACINGS = ["north", "east", "south", "west"]
Y_ROT = {"north": None, "east": 90, "south": 180, "west": 270}

# 绿 / 黄 / 红三色的灯位高度（与 c3_lens_* 的元素中心一致）
LAMP_Y = {"green": 0.0, "yellow": 8.0, "red": 16.0}


def element(x0, y0, x1, y1, angle=None, origin=None):
    el = {"from": [round(x0, 4), round(y0, 4), 12.9], "to": [round(x1, 4), round(y1, 4), 12.9]}
    if angle is not None:
        el["rotation"] = {"angle": angle, "axis": "z",
                          "origin": [round(origin[0], 4), round(origin[1], 4), 12.9]}
    el["faces"] = {"north": {"uv": [7.8, 7.8, 8.2, 8.2], "texture": "#lens"}}
    return el


def uturn_elements(dy):
    """掉头箭头：∩ 形 + 左侧朝下的箭头（两条 45° 斜带拼成箭尖）。

    灯面朝 -z，观察者站在 -z 侧看时 +x 落在左手边，所以「视觉左侧」对应模型 x 大的一侧：
    短柄与箭头在 x 大侧，长柄在 x 小侧。

    两翼各越过顶点「半个带宽」（0.425）：这样两条带的端面正好与对方的外侧边重合，
    下端外轮廓收成一个尖，端面也不会在尖下露出来。
    两翼内侧边之间会留下一个向上的 V 形空隙，用三块阶梯矩形在箭头内部填实，
    每块都落在两翼覆盖范围内，不会鼓出轮廓。
    """
    apex = (8.85, -2.15 + dy)
    reach = 1.75
    half = 0.425
    return [
        element(5.65, -2.0 + dy, 6.45, 2.2 + dy),                                     # 视觉右侧长柄
        element(5.65, 1.4 + dy, 9.25, 2.2 + dy),                                      # 顶部横条
        element(8.45, -1.25 + dy, 9.25, 2.2 + dy),                                    # 视觉左侧短柄
        element(apex[0] - reach, -2.575 + dy, apex[0] + half, -1.725 + dy, -45, apex),
        element(apex[0] - half, -2.575 + dy, apex[0] + reach, -1.725 + dy, 45, apex),
        # 两翼内侧的 V 形空隙：自下而上三级加宽，始终在箭头轮廓内
        element(8.65, -2.12 + dy, 9.05, -1.85 + dy),
        element(8.5, -1.85 + dy, 9.2, -1.6 + dy),
        element(8.3, -1.6 + dy, 9.4, -1.25 + dy),
    ]


def tram_element(x0, y0, x1, y1):
    """电车薄片：整张贴图铺满、亮度按朝上取，与 c3 灯镜一样不受方向明暗压暗。"""
    return {
        "from": [round(x0, 4), round(y0, 4), 12.9],
        "to": [round(x1, 4), round(y1, 4), 12.9],
        "shade_direction_override": "up",
        "faces": {"north": {"uv": [1.0, 1.0, 15.0, 15.0], "texture": "#lens"}},
    }


def tram_elements(color, dy):
    """电车信号：白竖条（通行）/ 蓝横条（禁行），都画在灯面中心。"""
    if color == "green":
        return [tram_element(7.3, -2.1 + dy, 8.7, 2.1 + dy)]
    return [tram_element(5.7, -0.7 + dy, 10.3, 0.7 + dy)]


def base_model(color):
    """以同名 c3 灯镜模型为模板，保留 parent / display 等外壳信息。"""
    return json.loads((MODELS / "block/display" / f"c3_lens_{color}.json").read_text(encoding="utf-8"))


def write_model(name, elements, texture):
    model = base_model("green")
    model["textures"] = {"lens": texture, "particle": PARTICLE}
    model["elements"] = elements
    (MODELS / "block/display" / f"{name}.json").write_text(
        json.dumps(model, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


def make_texture(name, rgb):
    path = TEXTURES / name
    image = Image.new("RGBA", (16, 16), rgb + (255,))
    image.save(path)


def load_display_blockstate():
    path = BLOCKSTATES / "traffic_light_display.json"
    return path, json.loads(path.read_text(encoding="utf-8"))


def rebuild_display_blockstate():
    path, data = load_display_blockstate()
    parts = [part for part in data["multipart"]
             if part["when"].get("kind") not in ("uturn", "tram")]

    # 掉头箭头：照抄左转箭头的条目结构（含倒计时数字层），只换 kinds 与模型名
    uturn_source = [part for part in data["multipart"] if part["when"].get("kind") == "left"]
    for part in uturn_source:
        clone = json.loads(json.dumps(part))
        clone["when"]["kind"] = "uturn"
        clone["apply"]["model"] = clone["apply"]["model"].replace("/left_", "/uturn_")
        parts.append(clone)

    # 电车直行：28 个显示状态 × 4 朝向，数字态一律回落到纯色薄片
    displays = sorted({part["when"]["display"] for part in data["multipart"]
                       if isinstance(part["when"].get("display"), str)})
    for facing in FACINGS:
        for display in displays:
            if display.startswith("green"):
                model = "mzyctransit:block/display/tram_green"
            elif display.startswith("red"):
                model = "mzyctransit:block/display/tram_red"
            else:
                model = "mzyctransit:block/display/c3_lens_yellow"
            apply = {"model": model}
            if Y_ROT[facing] is not None:
                apply["y"] = Y_ROT[facing]
            parts.append({"when": {"kind": "tram", "facing": facing, "display": display},
                          "apply": apply})

    data["multipart"] = parts
    path.write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    return len(parts)


def write_tram_block(family, preset, axis, zh_name):
    source = f"traffic_light_p{preset}_straight_{axis}"
    target = f"{family['prefix']}p{preset}_straight_{axis}_tram"
    data = json.loads((BLOCKSTATES / f"{source}.json").read_text(encoding="utf-8"))
    text = json.dumps(data, ensure_ascii=False, indent=2).replace(
        "mzyctransit:block/traffic_light_c3", family["model"])
    (BLOCKSTATES / f"{target}.json").write_text(text + "\n", encoding="utf-8")
    (MODELS / "item" / f"{target}.json").write_text(
        json.dumps({"parent": family["model"]}, ensure_ascii=False) + "\n", encoding="utf-8")
    return target


def read_lang(code):
    return json.loads((LANG / f"{code}.json").read_text(encoding="utf-8"))


def write_lang(code, data):
    (LANG / f"{code}.json").write_text(
        json.dumps(data, ensure_ascii=False, indent="\t") + "\n", encoding="utf-8")


FAMILIES = [
    {"prefix": "traffic_light_", "model": "mzyctransit:block/traffic_light_c3",
     "zh": "竖向红绿灯", "en": "Vertical Traffic Light", "source_key_prefix": "竖向红绿灯"},
    {"prefix": "traffic_light_c5_", "model": "mzyctransit:block/traffic_light_c5",
     "zh": "黄色红绿灯", "en": "Yellow Traffic Light", "source_key_prefix": "竖向红绿灯"},
    {"prefix": "traffic_light_h10_", "model": "mzyctransit:block/traffic_light_h10",
     "zh": "横向红绿灯", "en": "Horizontal Traffic Light", "source_key_prefix": "竖向红绿灯"},
]


def main():
    # ---- 掉头箭头三色模型
    for color in ("green", "yellow", "red"):
        write_model(f"uturn_{color}", uturn_elements(LAMP_Y[color]), LENS + color)

    # ---- 电车直行：贴图 + 白竖条 / 蓝横条（贴图取高亮色，与灯镜同为自发光部件）
    make_texture("traffic_light_tram_white.png", (255, 255, 255))
    make_texture("traffic_light_tram_blue.png", (60, 120, 255))
    write_model("tram_green", tram_elements("green", LAMP_Y["green"]), WHITE)
    write_model("tram_red", tram_elements("red", LAMP_Y["red"]), BLUE)

    total = rebuild_display_blockstate()

    # ---- 三个家族各 10 道电车直行灯
    zh = read_lang("zh_cn")
    en = read_lang("en_us")
    count = 0
    for family in FAMILIES:
        for preset in range(1, 6):
            for axis in ("ns", "ew"):
                target = write_tram_block(family, preset, axis, family["zh"])
                source_key = f"block.mzyctransit.traffic_light_p{preset}_straight_{axis}"
                zh_key = zh[source_key].replace("竖向红绿灯", family["zh"]).replace("直行", "电车直行")
                en_key = en[source_key].replace("Vertical Traffic Light", family["en"]).replace(
                    "Straight", "Tram Straight")
                zh[f"block.mzyctransit.{target}"] = zh_key
                en[f"block.mzyctransit.{target}"] = en_key
                count += 1
    write_lang("zh_cn", zh)
    write_lang("en_us", en)
    print(f"显示状态条目 {total} 条；电车直行灯 {count} 道")


if __name__ == "__main__":
    main()
