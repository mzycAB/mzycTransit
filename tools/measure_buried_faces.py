"""统计 c3 模型里有多少个面完全埋在其他元素的实体里（可安全剔除的候选），以及贴图的不透明覆盖情况。"""
import glob
import json
import os

MODEL_DIR = r"C:\Users\user\Desktop\5\mzycTransit-1.20.4\src\main\resources\assets\mzyctransit\models\block"
TARGETS = ["traffic_light_c3.json", "traffic_light_c3_red.json", "traffic_light_c3_green.json",
           "traffic_light_c3_yellow.json", "traffic_light_c3_left_red.json", "traffic_light_c3_left_green.json",
           "traffic_light_c3_left_yellow.json", "traffic_light_c3_right_red.json",
           "traffic_light_c3_right_green.json", "traffic_light_c3_right_yellow.json"]

# 面法线 → 该轴下标
NORMALS = {"east": (0, 1), "west": (0, -1), "up": (1, 1), "down": (1, -1), "south": (2, 1), "north": (2, -1)}


def buried(face, element, others):
    axis, sign = NORMALS[face]
    lo = [element["from"][i] for i in range(3)]
    hi = [element["to"][i] for i in range(3)]
    plane = hi[axis] if sign > 0 else lo[axis]
    rect_axes = [i for i in range(3) if i != axis]
    r0 = [lo[i] for i in rect_axes]
    r1 = [hi[i] for i in rect_axes]
    for other in others:
        if other is element:
            continue
        if other.get("rotation"):
            continue
        olo, ohi = other["from"], other["to"]
        # 其他元素必须紧贴在这个面之外、朝里延伸
        if sign > 0 and abs(olo[axis] - plane) > 1e-6:
            continue
        if sign < 0 and abs(ohi[axis] - plane) > 1e-6:
            continue
        if ohi[axis] <= olo[axis]:
            continue
        if all(olo[i] <= r0[k] and ohi[i] >= r1[k] for k, i in enumerate(rect_axes)):
            return True
    return False


total = buried_total = 0
for name in TARGETS:
    path = os.path.join(MODEL_DIR, name)
    data = json.load(open(path, encoding="utf-8"))
    elements = data["elements"]
    faces = 0
    hidden = 0
    for element in elements:
        for face in (element.get("faces") or {}):
            faces += 1
            if not element.get("rotation") and buried(face, element, elements):
                hidden += 1
    total += faces
    buried_total += hidden
    print(f"{name}: 面 {faces}, 完全埋入 {hidden}")

print(f"\n合计 面 {total}, 完全埋入可剔除 {buried_total} ({buried_total * 100 / total:.1f}%)")
