"""把箭头 / 数码管 / 灯圈改成零厚度单面板（z=12.9，只保留 north 面），并让灯圈板只占圆的外接方。"""
import glob
import json
import math
import os

MODEL_DIR = r"C:\Users\user\Desktop\5\mzycTransit-1.20.4\src\main\resources\assets\mzyctransit\models\block"
PLANE_Z = 12.9
RADIUS = 2.7768          # 箭头最远端到灯中心的距离
CENTER_X = 8.0
LENS_UV = [1.0, 1.0, 15.0, 15.0]   # 贴图 64px 里圆占 4..60px，裁到外接方


def display_texture(element):
    faces = element.get("faces") or {}
    for face in faces.values():
        texture = face.get("texture")
        if texture in ("#lens", "#seg"):
            return texture
    return None


files = sorted(
    glob.glob(os.path.join(MODEL_DIR, "traffic_light_c3_left_*.json"))
    + glob.glob(os.path.join(MODEL_DIR, "traffic_light_c3_right_*.json"))
    + glob.glob(os.path.join(MODEL_DIR, "traffic_light_c3_digit_*.json"))
    + [os.path.join(MODEL_DIR, f"traffic_light_c3_{c}.json") for c in ("red", "green", "yellow")]
)

total = 0
for path in files:
    data = json.load(open(path, encoding="utf-8"))
    changed = 0
    for element in data.get("elements", []):
        texture = display_texture(element)
        if texture is None:
            continue
        # 零厚度：前端面与后端面重合在 z=12.9
        element["from"][2] = PLANE_Z
        element["to"][2] = PLANE_Z
        # 只留朝外的 north 面，避免正反两面共面重复
        north = element["faces"]["north"]
        element["faces"] = {"north": {"uv": north["uv"], "texture": north["texture"]}}
        # 灯圈板收紧到圆的外接方，并裁剪 uv，避免压到遮罩墙
        if texture == "#lens" and os.path.basename(path) in (
                "traffic_light_c3_red.json", "traffic_light_c3_green.json", "traffic_light_c3_yellow.json"):
            center_y = (element["from"][1] + element["to"][1]) / 2
            element["from"][0] = round(CENTER_X - RADIUS, 4)
            element["to"][0] = round(CENTER_X + RADIUS, 4)
            element["from"][1] = round(center_y - RADIUS, 4)
            element["to"][1] = round(center_y + RADIUS, 4)
            element["faces"]["north"]["uv"] = LENS_UV
        rotation = element.get("rotation")
        if rotation and rotation.get("axis") == "z":
            rotation["origin"][2] = PLANE_Z
        changed += 1
    if changed:
        with open(path, "w", encoding="utf-8") as handle:
            json.dump(data, handle, ensure_ascii=False, indent=2)
            handle.write("\n")
        print(f"{os.path.basename(path)}: flat planes = {changed}")
        total += changed

print("total flat display elements =", total)
print("circle bbox =", round(CENTER_X - RADIUS, 4), "..", round(CENTER_X + RADIUS, 4))
print("圆贴图直径 =", round(RADIUS * 2 * 10, 2), "px")
