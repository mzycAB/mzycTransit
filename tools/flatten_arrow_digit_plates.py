"""把圆圈灯镜片、左/右转箭头、倒计时数码管统一成 0.01 厚的贴面（z 12.9→12.91，贴合灯腔面）。"""
import json
import glob
import os

MODEL_DIR = r"C:\Users\user\Desktop\5\mzycTransit-1.20.4\src\main\resources\assets\mzyctransit\models\block"
FRONT = 12.9
BACK = 12.91

files = [
    os.path.join(MODEL_DIR, f"traffic_light_c3_{n}.json")
    for n in (
        "left_red", "left_yellow", "left_green",
        "right_red", "right_yellow", "right_green",
        "red", "green", "yellow",
    )
]
files += sorted(glob.glob(os.path.join(MODEL_DIR, "traffic_light_c3_digit_*.json")))


def is_display(element):
    faces = element.get("faces") or {}
    for face in faces.values():
        tex = face.get("texture")
        if tex in ("#lens", "#seg"):
            return True
    return False


total = 0
for path in files:
    with open(path, "r", encoding="utf-8") as handle:
        data = json.load(handle)

    changed = 0
    for element in data.get("elements", []):
        if not is_display(element):
            continue
        fz = float(element["from"][2])
        tz = float(element["to"][2])
        if abs(tz - fz) > 0.3:
            continue
        element["from"][2] = FRONT
        element["to"][2] = BACK
        rotation = element.get("rotation")
        if rotation and rotation.get("axis") == "z":
            rotation["origin"][2] = FRONT
        changed += 1

    if changed == 0:
        continue

    with open(path, "w", encoding="utf-8") as handle:
        json.dump(data, handle, ensure_ascii=False, indent=2)
        handle.write("\n")
    print(f"{os.path.basename(path)}: display_elements={changed}")
    total += changed

print(f"total display elements = {total}")
