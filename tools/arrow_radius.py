"""算出左/右转箭头相对灯中心的几何半径（到最远端的距离），供圆圈灯镜片定半径。"""
import glob
import json
import math
import os

MODEL_DIR = r"C:\Users\user\Desktop\5\mzycTransit-1.20.4\src\main\resources\assets\mzyctransit\models\block"
CENTER = (8.0, 8.0)


def corners(element):
    xs = (element["from"][0], element["to"][0])
    ys = (element["from"][1], element["to"][1])
    pts = [(x, y) for x in xs for y in ys]
    rotation = element.get("rotation")
    if rotation:
        ox, oy = rotation["origin"][0], rotation["origin"][1]
        angle = math.radians(rotation["angle"])
        rotated = []
        for px, py in pts:
            dx, dy = px - ox, py - oy
            rotated.append((ox + dx * math.cos(angle) - dy * math.sin(angle),
                            oy + dx * math.sin(angle) + dy * math.cos(angle)))
        return rotated
    return pts


def plates(path):
    data = json.load(open(path, encoding="utf-8"))
    out = []
    for element in data.get("elements", []):
        textures = {face.get("texture") for face in (element.get("faces") or {}).values()}
        if "#lens" in textures and element["to"][2] - element["from"][2] < 0.3:
            out.append(element)
    return out


for path in sorted(glob.glob(os.path.join(MODEL_DIR, "traffic_light_c3_*_*.json"))):
    name = os.path.basename(path)
    if not (name.startswith("traffic_light_c3_left_") or name.startswith("traffic_light_c3_right_")):
        continue
    pts = []
    for element in plates(path):
        pts.extend(corners(element))
    ys = [p[1] for p in pts]
    lamp_center_y = round((min(ys) + max(ys)) / 2, 3)
    center = (CENTER[0], lamp_center_y)
    farthest = max(pts, key=lambda p: math.hypot(p[0] - center[0], p[1] - center[1]))
    radius = math.hypot(farthest[0] - center[0], farthest[1] - center[1])
    print(f"{name}: 灯中心 {center}, 最远端 {tuple(round(v, 4) for v in farthest)}")
    print(f"    x 范围 {round(min(p[0] for p in pts), 3)}..{round(max(p[0] for p in pts), 3)}, "
          f"y 范围 {round(min(ys), 3)}..{round(max(ys), 3)}, 半径 = {radius:.4f}")
    # 相对镜片中心（x=8.05）的同一半径，便于核对
    radius_805 = max(math.hypot(p[0] - 8.05, p[1] - lamp_center_y) for p in pts)
    print(f"    以 x=8.05 为中心时半径 = {radius_805:.4f}")
