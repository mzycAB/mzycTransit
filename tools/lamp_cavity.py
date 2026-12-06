"""量一下灯腔在镜片深度(z=12.9)处的内壁范围，判断镜片圆与“遮罩”两侧的真实间隙。"""
import json
import os

MODEL_DIR = r"C:\Users\user\Desktop\5\mzycTransit-1.20.4\src\main\resources\assets\mzyctransit\models\block"
TARGET_Z = 12.9
LAMP_Y = {"red": 16.0, "yellow": 8.0, "green": 0.0}

for color, cy in LAMP_Y.items():
    path = os.path.join(MODEL_DIR, f"traffic_light_c3_{color}.json")
    data = json.load(open(path, encoding="utf-8"))
    print(f"== {color} (灯中心 y={cy})")
    left_edge = []
    right_edge = []
    top_edge = []
    bottom_edge = []
    for element in data.get("elements", []):
        textures = {face.get("texture") for face in (element.get("faces") or {}).values()}
        if "#lens" in textures:
            fx, fy, fz, tx, ty, tz = (*element["from"], *element["to"])
            print(f"   镜片 x {fx}..{tx} (中心 {(fx+tx)/2}), y {fy}..{ty} (中心 {(fy+ty)/2}), z {fz}..{tz}")
            continue
        fx, fy, fz, tx, ty, tz = (*element["from"], *element["to"])
        if not (fz <= TARGET_Z <= tz):
            continue
        # 只看灯口附近、且贴着灯的墙
        if abs((fy + ty) / 2 - cy) > 6 or abs((fx + tx) / 2 - 8) > 6:
            continue
        if abs(tx - 5) < 0.4:      # 左墙内表面大约在 5 附近
            left_edge.append(round(tx, 3))
        if abs(fx - 11) < 0.4:     # 右墙内表面大约在 11 附近
            right_edge.append(round(fx, 3))
        if abs(ty - (cy + 3)) < 0.5:
            bottom_edge.append(round(ty, 3))
        if abs(fy - (cy + 3)) < 0.5:
            top_edge.append(round(fy, 3))
    print(f"   左墙内表面候选 x: {sorted(set(left_edge))}  -> max {max(left_edge) if left_edge else None}")
    print(f"   右墙内表面候选 x: {sorted(set(right_edge))} -> min {min(right_edge) if right_edge else None}")
