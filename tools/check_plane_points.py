"""逐顶点核对：零厚度显示面的每个角点是否落在灯体元素（含旋转件的 AABB）内部。"""
import glob
import json
import math
import os

MODEL_DIR = r"C:\Users\user\Desktop\5\mzycTransit-1.20.4\src\main\resources\assets\mzyctransit\models\block"


def is_display(element):
    faces = element.get("faces") or {}
    return any(face.get("texture") in ("#lens", "#seg") for face in faces.values())


def quad_points(element):
    xs = (element["from"][0], element["to"][0])
    ys = (element["from"][1], element["to"][1])
    rotation = element.get("rotation")
    points = []
    samples = 5
    for i in range(samples):
        t = i / (samples - 1)
        for fx in (0, 1):
            for fy in (0, 1):
                px = xs[fx] if fy in (0, 1) else xs[fx]
                py = ys[fy]
            # 四条边都采样
    for i in range(samples):
        t = i / (samples - 1)
        edges = [
            (xs[0] + (xs[1] - xs[0]) * t, ys[0]),
            (xs[0] + (xs[1] - xs[0]) * t, ys[1]),
            (xs[0], ys[0] + (ys[1] - ys[0]) * t),
            (xs[1], ys[0] + (ys[1] - ys[0]) * t),
        ]
        for px, py in edges:
            if rotation:
                ox, oy = rotation["origin"][0], rotation["origin"][1]
                angle = math.radians(rotation["angle"])
                dx, dy = px - ox, py - oy
                points.append((ox + dx * math.cos(angle) - dy * math.sin(angle),
                               oy + dx * math.sin(angle) + dy * math.cos(angle)))
            else:
                points.append((px, py))
    return points


def inside(px, py, box):
    x0, y0, z0, x1, y1, z1 = box
    return x0 <= px <= x1 and y0 <= py <= y1


hits = []
files = sorted(
    glob.glob(os.path.join(MODEL_DIR, "traffic_light_c3_left_*.json"))
    + glob.glob(os.path.join(MODEL_DIR, "traffic_light_c3_right_*.json"))
    + glob.glob(os.path.join(MODEL_DIR, "traffic_light_c3_digit_*.json"))
    + [os.path.join(MODEL_DIR, f"traffic_light_c3_{c}.json") for c in ("red", "green", "yellow")]
)

for path in files:
    name = os.path.basename(path)
    data = json.load(open(path, encoding="utf-8"))
    planes = [e for e in data.get("elements", []) if is_display(e)]
    bodies = [e for e in data.get("elements", []) if not is_display(e)]
    for element in planes:
        for px, py in quad_points(element):
            for body in bodies:
                box = (body["from"][0], body["from"][1], body["from"][2],
                       body["to"][0], body["to"][1], body["to"][2])
                if not (box[2] <= 12.9 <= box[5]):
                    continue
                if inside(px, py, box):
                    hits.append(f"{name}: 点 ({round(px,3)}, {round(py,3)}) 落在灯体 {body['from']}..{body['to']}")
                    break

print("落在灯体 AABB 内的采样点数 =", len(hits))
for item in hits[:12]:
    print("  ", item)
