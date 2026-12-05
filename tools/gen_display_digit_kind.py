"""给「显示部件索引方块」补上 kind=digit 的倒计时条目。

现有方块状态里，倒计时是两条 multipart 合起来的：灯镜（按 kind 与颜色）+ 数码管
（kind=c3，模型名里带 digit）。横向红绿灯的灯镜要挪到各自颜色的那一格、数字却留在
中灯，两者不能一起平移，所以把数码管单独拆成 kind=digit 一层，渲染器按需分两次画。

这里只搬「模型名含 digit」的那一条，把 kind 换成 digit（连同 apply 里的朝向旋转）。
脚本先清掉已有的 digit 条目再重建，可重复执行。
"""

import json
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
TARGET = ROOT / "src/main/resources/assets/mzyctransit/blockstates/traffic_light_display.json"

DIGIT_DISPLAY = re.compile(r"^(green|red)_\d+$")


def main():
    data = json.loads(TARGET.read_text(encoding="utf-8"))
    parts = [p for p in data["multipart"] if p.get("when", {}).get("kind") != "digit"]
    added = []
    for part in parts:
        when = part.get("when", {})
        if when.get("kind") != "c3" or not DIGIT_DISPLAY.match(when.get("display", "")):
            continue
        if "digit" not in part["apply"]["model"]:
            continue
        added.append({"when": dict(when, kind="digit"), "apply": part["apply"]})
    parts.extend(added)
    data["multipart"] = parts
    TARGET.write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(f"kind=digit 条目 {len(added)} 条（multipart 共 {len(parts)} 条）")


if __name__ == "__main__":
    main()
