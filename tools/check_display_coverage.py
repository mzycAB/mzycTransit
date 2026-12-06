"""自检：显示部件覆盖度 + 引用的模型文件是否都存在。"""
from __future__ import annotations

import json
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
ASSETS = ROOT / "src" / "main" / "resources" / "assets" / "mzyctransit"
DISPLAY_BS = ASSETS / "blockstates" / "traffic_light_display.json"
DISPLAY_JAVA = ROOT / "src" / "main" / "java" / "com" / "mzycab" / "mzyctransit" / "block" / "Display.java"


def enum_names() -> set[str]:
    text = DISPLAY_JAVA.read_text(encoding="utf-8")
    body = text.split("public enum Display", 1)[1].split(";", 1)[0]
    return set(re.findall(r'"(red_\d+|green_\d+)"', body))


def main() -> None:
    parts = json.loads(DISPLAY_BS.read_text(encoding="utf-8"))["multipart"]
    displays = {part["when"]["display"] for part in parts if "display" in part.get("when", {})}
    counted = sorted(name for name in enum_names())
    missing = [name for name in counted if name not in displays]
    print("数码显示：枚举", len(counted), "部件覆盖", len(displays), "缺失", missing)

    missing_models = []
    for part in parts:
        model = part["apply"]["model"].split(":", 1)[1]
        if not (ASSETS / "models" / (model + ".json")).exists():
            missing_models.append(model)
    print("缺失模型", sorted(set(missing_models)) or "无")


if __name__ == "__main__":
    main()
