#!/usr/bin/env python3
"""生成相位 7（常亮）红绿灯的 blockstate 与语言条目。

相位 7 与相位 1..5 走同一套“右键普通红绿灯 → 换成对应灯块”的流程：
- 竖向 / 黄色 / 横向三个家族：掉头 / 左转 / 直行（圆圈、箭头、电车三版）/ 右转 × 红黄绿 = 54 个方块；
- 人行红绿灯：只有直行，人形分常亮红 / 常亮绿 = 2 个方块。
都没有物品，blockstate 只有“外壳随朝向旋转”这一层，灯镜 / 人形 / 数字由方块实体渲染器画。
"""

from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
ASSETS = ROOT / "src/main/resources/assets/mzyctransit"
BLOCKSTATES = ASSETS / "blockstates"
ITEM_MODELS = ASSETS / "models/item"
LANG = ASSETS / "lang"

FAMILIES = [
    ("", "traffic_light_c3", "竖向红绿灯", "Vertical Light"),
    ("_c5", "traffic_light_c5", "黄色红绿灯", "Yellow Light"),
    ("_h10", "traffic_light_h10", "横向红绿灯", "Horizontal Light"),
]

VARIANTS = [
    ("left", "左转", "Left"),
    ("straight_arrow", "箭头直行", "Straight Arrow"),
    ("straight", "直行", "Straight"),
    ("straight_tram", "电车直行", "Tram"),
    ("right", "右转", "Right"),
    ("uturn", "掉头", "U-Turn"),
]

COLORS = [
    ("red", "红", "Red"),
    ("yellow", "黄", "Yellow"),
    ("green", "绿", "Green"),
]

# 人行红绿灯的相位 7：人形常亮，只有红 / 绿两种（行人没有黄灯）
PEDESTRIAN = [
    ("traffic_light_r2_static_red", "人行红绿灯", "Pedestrian Light", "直行", "Straight", "红", "Red"),
    ("traffic_light_r2_static_green", "人行红绿灯", "Pedestrian Light", "直行", "Straight", "绿", "Green"),
]

MULTIPART = """{{
  "multipart": [
    {{
      "when": {{
        "facing": "north"
      }},
      "apply": {{
        "model": "mzyctransit:block/{model}"
      }}
    }},
    {{
      "when": {{
        "facing": "east"
      }},
      "apply": {{
        "model": "mzyctransit:block/{model}",
        "y": 90
      }}
    }},
    {{
      "when": {{
        "facing": "south"
      }},
      "apply": {{
        "model": "mzyctransit:block/{model}",
        "y": 180
      }}
    }},
    {{
      "when": {{
        "facing": "west"
      }},
      "apply": {{
        "model": "mzyctransit:block/{model}",
        "y": 270
      }}
    }}
  ]
}}
"""

R2_VARIANTS = """{{
  "variants": {{
    "facing=north": {{
      "model": "mzyctransit:block/{model}"
    }},
    "facing=east": {{
      "model": "mzyctransit:block/{model}",
      "y": 90
    }},
    "facing=south": {{
      "model": "mzyctransit:block/{model}",
      "y": 180
    }},
    "facing=west": {{
      "model": "mzyctransit:block/{model}",
      "y": 270
    }}
  }}
}}
"""


def block_id(family_suffix, variant, color):
    return f"traffic_light{family_suffix}_static_{variant}_{color}"


def write_blockstates():
    written = 0
    for suffix, model, _, _ in FAMILIES:
        for variant, _, _ in VARIANTS:
            for color, _, _ in COLORS:
                path = BLOCKSTATES / f"{block_id(suffix, variant, color)}.json"
                path.write_text(MULTIPART.format(model=model), encoding="utf-8")
                written += 1
    for name, *_ in PEDESTRIAN:
        path = BLOCKSTATES / f"{name}.json"
        path.write_text(R2_VARIANTS.format(model="traffic_light_r2"), encoding="utf-8")
        written += 1
    return written


def write_item_models():
    """物品图标沿用同家族的被点亮外壳模型（与相位 1..5 的物品图标做法一致）。"""
    written = 0
    for suffix, model, _, _ in FAMILIES:
        for variant, _, _ in VARIANTS:
            for color, _, _ in COLORS:
                path = ITEM_MODELS / f"{block_id(suffix, variant, color)}.json"
                path.write_text(f'{{"parent": "mzyctransit:block/{model}"}}\n', encoding="utf-8")
                written += 1
    for name, *_ in PEDESTRIAN:
        path = ITEM_MODELS / f"{name}.json"
        path.write_text('{"parent": "mzyctransit:block/traffic_light_r2"}\n', encoding="utf-8")
        written += 1
    return written


def entries():
    result = []
    for suffix, _, cn_family, en_family in FAMILIES:
        for variant, cn_variant, en_variant in VARIANTS:
            for color, cn_color, en_color in COLORS:
                name = block_id(suffix, variant, color)
                result.append((
                    f"block.mzyctransit.{name}",
                    f"{cn_family}-相位7-{cn_variant}-常亮{cn_color}灯",
                    f"{en_family} - Phase 7 - {en_variant} - Steady {en_color}",
                ))
    for name, cn_family, en_family, cn_variant, en_variant, cn_color, en_color in PEDESTRIAN:
        result.append((
            f"block.mzyctransit.{name}",
            f"{cn_family}-相位7-{cn_variant}-常亮{cn_color}灯",
            f"{en_family} - Phase 7 - {en_variant} - Steady {en_color}",
        ))
    return result


def rewrite_lang():
    """删掉旧的相位 7 条目再追加，值改了名也能正确更新。"""
    written = 0
    for lang in ("zh_cn", "en_us"):
        path = LANG / f"{lang}.json"
        lines = path.read_text(encoding="utf-8").splitlines()
        kept = [line for line in lines if "_static_" not in line]
        body = "\n".join(kept).rstrip()
        assert body.endswith("}"), f"{path.name} 结构异常"
        body = body[:-1].rstrip()
        if not body.endswith(","):
            body += ","
        fresh = []
        for key, zh, en in entries():
            value = zh if lang == "zh_cn" else en
            fresh.append(f'\t"{key}": "{value}"')
        written += len(fresh)
        path.write_text(body + "\n" + ",\n".join(fresh) + "\n}\n", encoding="utf-8")
    return written


if __name__ == "__main__":
    count = write_blockstates()
    count_items = write_item_models()
    count_lang = rewrite_lang()
    print(f"blockstate {count} 个，物品模型 {count_items} 个，语言条目 {count_lang} 条")
