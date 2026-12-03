"""把圆圈灯镜片板对中到灯腔中心 x=8.0（原板 4.85..11.25 偏心 0.05）。"""
import json
import os

MODEL_DIR = r"C:\Users\user\Desktop\5\mzycTransit-1.20.4\src\main\resources\assets\mzyctransit\models\block"
TARGET_CENTER_X = 8.0

for color in ("red", "yellow", "green"):
    path = os.path.join(MODEL_DIR, f"traffic_light_c3_{color}.json")
    data = json.load(open(path, encoding="utf-8"))
    changed = 0
    for element in data.get("elements", []):
        textures = {face.get("texture") for face in (element.get("faces") or {}).values()}
        if "#lens" not in textures:
            continue
        width = element["to"][0] - element["from"][0]
        element["from"][0] = round(TARGET_CENTER_X - width / 2, 4)
        element["to"][0] = round(TARGET_CENTER_X + width / 2, 4)
        changed += 1
        print(f"{color}: 镜片 x {element['from'][0]}..{element['to'][0]} (中心 {TARGET_CENTER_X}), "
              f"y {element['from'][1]}..{element['to'][1]}, z {element['from'][2]}..{element['to'][2]}")
    with open(path, "w", encoding="utf-8") as handle:
        json.dump(data, handle, ensure_ascii=False, indent=2)
        handle.write("\n")
    print(f"{color}: lens elements adjusted = {changed}")
