"""核对：显示面是否为零厚度单面，是否与灯体元素在 z=12.9 平面上相交，以及与遮罩墙的余量。"""
import glob
import json
import os

MODEL_DIR = r"C:\Users\user\Desktop\5\mzycTransit-1.20.4\src\main\resources\assets\mzyctransit\models\block"
PLANE_Z = 12.9
LAMP_Y = {"red": 16.0, "yellow": 8.0, "green": 0.0}


def is_display(element):
    faces = element.get("faces") or {}
    return any(face.get("texture") in ("#lens", "#seg") for face in faces.values())


def rotated_bbox(element):
    xs = (element["from"][0], element["to"][0])
    ys = (element["from"][1], element["to"][1])
    rotation = element.get("rotation")
    if not rotation:
        return min(xs), min(ys), max(xs), max(ys)
    import math
    ox, oy = rotation["origin"][0], rotation["origin"][1]
    angle = math.radians(rotation["angle"])
    pts = []
    for px in xs:
        for py in ys:
            dx, dy = px - ox, py - oy
            pts.append((ox + dx * math.cos(angle) - dy * math.sin(angle),
                        oy + dx * math.sin(angle) + dy * math.cos(angle)))
    return min(p[0] for p in pts), min(p[1] for p in pts), max(p[0] for p in pts), max(p[1] for p in pts)


problems = []
files = sorted(
    glob.glob(os.path.join(MODEL_DIR, "traffic_light_c3_left_*.json"))
    + glob.glob(os.path.join(MODEL_DIR, "traffic_light_c3_right_*.json"))
    + glob.glob(os.path.join(MODEL_DIR, "traffic_light_c3_digit_*.json"))
    + [os.path.join(MODEL_DIR, f"traffic_light_c3_{c}.json") for c in ("red", "green", "yellow")]
)

for path in files:
    name = os.path.basename(path)
    data = json.load(open(path, encoding="utf-8"))
    planes = []
    shell = []
    for element in data.get("elements", []):
        if is_display(element):
            planes.append(element)
        else:
            shell.append(element)

    for element in planes:
        fz, tz = element["from"][2], element["to"][2]
        if abs(fz - PLANE_Z) > 1e-9 or abs(tz - PLANE_Z) > 1e-9:
            problems.append(f"{name}: 非零厚度 z {fz}..{tz}")
        if set(element["faces"].keys()) != {"north"}:
            problems.append(f"{name}: 面不是单面 {sorted(element['faces'])}")

    # 平面上有没有灯体元素穿过（x/y 重叠且 z 覆盖 12.9）
    for element in planes:
        x0, y0, x1, y1 = rotated_bbox(element)
        for body in shell:
            bx0, by0, bz0 = body["from"]
            bx1, by1, bz1 = body["to"]
            if not (bz0 <= PLANE_Z <= bz1):
                continue
            if x1 <= bx0 or x0 >= bx1 or y1 <= by0 or y0 >= by1:
                continue
            problems.append(f"{name}: 与灯体元素相交 {body['from']}..{body['to']} (平面 {round(x0,3)}..{round(x1,3)}, {round(y0,3)}..{round(y1,3)})")
            break

    lens = [element for element in planes if "#lens" in {f.get("texture") for f in element["faces"].values()}
            and name in ("traffic_light_c3_red.json", "traffic_light_c3_green.json", "traffic_light_c3_yellow.json")]
    if lens:
        element = lens[0]
        print(f"{name}: 灯圈板 x {element['from'][0]}..{element['to'][0]} "
              f"y {element['from'][1]}..{element['to'][1]} uv={element['faces']['north']['uv']}")

print("\n问题数 =", len(problems))
for item in problems[:20]:
    print("  ", item)
