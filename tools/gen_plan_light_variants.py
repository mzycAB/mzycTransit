"""为其它外型的红绿灯生成与竖向红绿灯（c3）一一对应的相位灯资源。

竖向红绿灯的 50 个相位灯（圆形版 + 箭头版直行 + 各功能的南北/东西版，实际以 blockstates
目录里已有的 traffic_light_p*.json 为准）每个都有一份 blockstate、物品模型与语言键，
相位逻辑全在 Java 里，模型只负责外壳。所以其它外型的灯只需要：

* blockstate：照抄竖向那一份，只把引用的模型换成自己的外壳模型；
* 物品模型：父模型指向自己的外壳模型；
* 语言键：把名字里的「竖向红绿灯」换成自己的名字。

目前处理两套：黄色红绿灯（c5）与横向红绿灯（h10）。重复执行安全：同名文件直接覆盖，
语言键按 key 去重后写回。
"""

import json
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
ASSETS = ROOT / "src/main/resources/assets/mzyctransit"
BLOCKSTATES = ASSETS / "blockstates"
MODELS = ASSETS / "models"
LANG = ASSETS / "lang"

SOURCE_MODEL = "mzyctransit:block/traffic_light_c3"

# 前缀与 Java 里的 id 规则保持一致：traffic_light_ + 前缀 + 相位灯后缀
FAMILIES = [
    {
        "prefix": "traffic_light_c5_",
        "model": "mzyctransit:block/traffic_light_c5",
        "zh": "黄色红绿灯",
        "en": "Yellow Traffic Light",
    },
    {
        "prefix": "traffic_light_h10_",
        "model": "mzyctransit:block/traffic_light_h10",
        "zh": "横向红绿灯",
        "en": "Horizontal Traffic Light",
    },
]


def c3_light_names():
    return [path.stem for path in sorted(BLOCKSTATES.glob("traffic_light_p*.json"))]


def write_blockstate(source, target, model):
    data = json.loads((BLOCKSTATES / f"{source}.json").read_text(encoding="utf-8"))
    text = json.dumps(data, ensure_ascii=False, indent=2).replace(SOURCE_MODEL, model)
    (BLOCKSTATES / f"{target}.json").write_text(text + "\n", encoding="utf-8")


def write_item_model(target, model):
    (MODELS / "item" / f"{target}.json").write_text(
        json.dumps({"parent": model}, ensure_ascii=False) + "\n", encoding="utf-8")


def read_lang(code):
    return json.loads((LANG / f"{code}.json").read_text(encoding="utf-8"))


def write_lang(code, data):
    (LANG / f"{code}.json").write_text(
        json.dumps(data, ensure_ascii=False, indent="\t") + "\n", encoding="utf-8")


def suffix(name):
    """traffic_light_p1_straight_ns → p1_straight_ns"""
    return name[len("traffic_light_"):]


def main():
    names = c3_light_names()
    zh = read_lang("zh_cn")
    en = read_lang("en_us")
    for family in FAMILIES:
        for name in names:
            target = family["prefix"] + suffix(name)
            write_blockstate(name, target, family["model"])
            write_item_model(target, family["model"])
            key = f"block.mzyctransit.{target}"
            source_key = f"block.mzyctransit.{name}"
            zh_text = zh.get(source_key)
            en_text = en.get(source_key)
            if zh_text is None or en_text is None:
                raise SystemExit(f"缺少 {name} 的语言键")
            zh[key] = zh_text.replace("竖向红绿灯", family["zh"])
            en[key] = en_text.replace("Vertical Traffic Light", family["en"])
    write_lang("zh_cn", zh)
    write_lang("en_us", en)
    print(f"生成 {len(FAMILIES)} 套 × {len(names)} 个相位灯资源")


if __name__ == "__main__":
    main()
