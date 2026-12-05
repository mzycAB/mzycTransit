#!/usr/bin/env python3
"""给相位 6 的按钮红灯补 16~21 两个数字的数码管模型。

相位 1..5 的红灯最多读 15 秒，所以历史模型只做到 15；相位 6 的按钮红灯
= 人行绿灯 + 1 秒缓冲（默认 21 秒），需要 16..21 这 6 个数。

做法：从红灯 "08" 的模型里拆出左右两位数字各 7 段的矩形（模型里 x 大的一侧
是十位，和渲染时的镜像一致），再按七段码拼出任意数字，faces / uv / 贴图原样照抄。
"""

import json
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
ASSETS = ROOT / "src/main/resources/assets/mzyctransit"
MODELS = ASSETS / "models/block"
BLOCKSTATES = ASSETS / "blockstates"

TEMPLATE = "traffic_light_c3_digit_red_08"
SPLIT_X = 8.0
SPLIT_ROW_HIGH = 8.9
SPLIT_ROW_LOW = 7.4
SPLIT_COL = 7.95

# 七段码：a 上 / b 右上 / c 右下 / d 下 / e 左下 / f 左上 / g 中
DIGITS = {
    0: "abcdef",
    1: "bc",
    2: "abged",
    3: "abgcd",
    4: "fgbc",
    5: "afgcd",
    6: "afgecd",
    7: "abc",
    8: "abcdefg",
    9: "abcdfg",
}

NUMBERS = [16, 17, 18, 19, 20, 21]


def segment_of(element):
    x0, y0, _ = (float(v) for v in element["from"])
    x1, y1, _ = (float(v) for v in element["to"])
    cy = (y0 + y1) / 2.0
    cx = (x0 + x1) / 2.0
    if (x1 - x0) > (y1 - y0):
        if cy > SPLIT_ROW_HIGH:
            return "a"
        if cy > SPLIT_ROW_LOW:
            return "g"
        return "d"
    left_column = cx < 8.75 if cx > SPLIT_X else cx < 6.6
    if cy > SPLIT_COL:
        return "f" if left_column else "b"
    return "e" if left_column else "c"


def main():
    template = json.loads((MODELS / f"{TEMPLATE}.json").read_text(encoding="utf-8"))
    # 模板是 "08"：个位 8 在模型 x 较小的一侧（与游戏的镜像渲染一致），十位 0 没有中段。
    # 十位的七段由个位整体平移 +2.8 得到（两位数字框完全对称）。
    ones = {}
    for element in template["elements"]:
        cx = (float(element["from"][0]) + float(element["to"][0])) / 2.0
        if cx <= SPLIT_X:
            ones[segment_of(element)] = element
    if len(ones) != 7:
        raise SystemExit(f"个位只找到 {len(ones)} 段，模板不对")

    tens = {}
    for segment, element in ones.items():
        copy = json.loads(json.dumps(element))
        copy["from"][0] = round(copy["from"][0] + 2.8, 4)
        copy["to"][0] = round(copy["to"][0] + 2.8, 4)
        tens[segment] = copy

    digits = {"ones": ones, "tens": tens}

    for number in NUMBERS:
        tens, ones = divmod(number, 10)
        elements = []
        for side, digit in (("ones", ones), ("tens", tens)):
            for segment in DIGITS[digit]:
                elements.append(json.loads(json.dumps(digits[side][segment])))
        model = {
            "parent": template["parent"],
            "textures": template["textures"],
            "elements": elements,
        }
        path = MODELS / f"traffic_light_c3_digit_red_{number:02d}.json"
        path.write_text(json.dumps(model, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")

    # 显示索引方块：给每个数字补 4 个朝向
    state_path = BLOCKSTATES / "traffic_light_display.json"
    state = json.loads(state_path.read_text(encoding="utf-8"))
    have = set()
    for part in state["multipart"]:
        when = part["when"]
        have.add((when.get("kind"), when.get("display"), when.get("facing")))

    added = 0
    for number in NUMBERS:
        display = f"red_{number:02d}"
        for facing, y in (("north", 0), ("east", 90), ("south", 180), ("west", 270)):
            if ("digit", display, facing) in have:
                continue
            apply = {"model": f"mzyctransit:block/traffic_light_c3_digit_red_{number:02d}"}
            if y:
                apply["y"] = y
            state["multipart"].append({
                "when": {"kind": "digit", "facing": facing, "display": display},
                "apply": apply,
            })
            added += 1
    state_path.write_text(json.dumps(state, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(f"生成 {len(NUMBERS)} 个红灯数字模型，显示索引补 {added} 个朝向")


if __name__ == "__main__":
    main()
