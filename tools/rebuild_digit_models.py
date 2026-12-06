"""按参考模型（traffic_light_c3_88_预览.json）的尺寸重排全部数码管模型。

参考模型的七段网格：段长 1.55、段厚 0.45、数字宽 2.45、数字高 4.45，
两位数字中心 y = 7.925（与旧模型相同），整体比旧模型矮 1.0 个单位。

旧模型的横段带 0.05 的缝、竖段偏长（2.0），这里统一换成参考网格：
每个元素按“横段 / 竖段”重新归属到新网格上，faces、UV、shade 原样保留。
重复执行安全（幂等）。
"""

import json
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
MODELS = ROOT / "src/main/resources/assets/mzyctransit/models/block"

# 参考网格
DIGIT_LEFT = {"left": 5.375, "right": 7.825}
DIGIT_RIGHT = {"left": 8.175, "right": 10.625}
THICK = 0.45
ROW_DOWN = (5.7, 6.15)
ROW_MIDDLE = (7.7, 8.15)
ROW_UP = (9.7, 10.15)
COL_DOWN = (6.15, 7.7)
COL_UP = (8.15, 9.7)
SPLIT_X = 8.0     # 左右两位数字的分界
SPLIT_ROW = 8.9   # 横段落在上 / 中 / 下的分界（旧模型的上中下中心：10.425 / 7.925 / 5.425）
SPLIT_COL = 7.95  # 竖段落在上 / 下的分界（旧模型中心：9.1 / 6.8）


def rebuild(element):
    x0, y0, z0 = (float(v) for v in element["from"])
    x1, y1, z1 = (float(v) for v in element["to"])
    cx = (x0 + x1) / 2.0
    cy = (y0 + y1) / 2.0
    digit = DIGIT_LEFT if cx < SPLIT_X else DIGIT_RIGHT

    if (x1 - x0) > (y1 - y0):
        # 横段：长度铺满两竖之间，厚度固定
        new_x0 = digit["left"] + THICK
        new_x1 = digit["right"] - THICK
        row = ROW_UP if cy > SPLIT_ROW else (ROW_MIDDLE if cy > 7.4 else ROW_DOWN)
        new_y0, new_y1 = row
    else:
        # 竖段：宽度固定，长度取半格
        on_left = cx < (digit["left"] + digit["right"]) / 2.0
        new_x0 = digit["left"] if on_left else digit["right"] - THICK
        new_x1 = new_x0 + THICK
        new_y0, new_y1 = COL_UP if cy > SPLIT_COL else COL_DOWN

    element["from"] = [round(new_x0, 4), round(new_y0, 4), round(z0, 4)]
    element["to"] = [round(new_x1, 4), round(new_y1, 4), round(z1, 4)]
    return element


def main():
    files = sorted(MODELS.glob("traffic_light_c3_digit_*.json"))
    for path in files:
        data = json.loads(path.read_text(encoding="utf-8"))
        for element in data["elements"]:
            rebuild(element)
        path.write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(f"重排 {len(files)} 个数码管模型")


if __name__ == "__main__":
    main()
