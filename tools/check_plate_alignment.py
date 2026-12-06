"""核对箭头/数码管贴面与圆圈灯镜片的厚度、平面、落点是否一致。"""
import glob
import json
import os

MODEL_DIR = r"C:\Users\user\Desktop\5\mzycTransit-1.20.4\src\main\resources\assets\mzyctransit\models\block"


def display_elements(path):
    data = json.load(open(path, encoding="utf-8"))
    out = []
    for element in data.get("elements", []):
        textures = {face.get("texture") for face in (element.get("faces") or {}).values()}
        if textures & {"#lens", "#seg"}:
            out.append(element)
    return out


def rotation_extent(element):
    """带 z 轴旋转的长方体，按 45° 放大包围盒（覆盖实际占用，够用作落点核对）"""
    if not element.get("rotation"):
        return element["from"][:2] + element["to"][:2]
    origin = element["rotation"]["origin"][:2]
    corners = []
    for cx in (element["from"][0], element["to"][0]):
        for cy in (element["from"][1], element["to"][1]):
            dx, dy = cx - origin[0], cy - origin[1]
            for sx, sy in ((1, 1), (-1, 1), (1, -1), (-1, -1)):
                corners.append((abs(dx) + abs(dy) if sx * sy > 0 else None,))
    # 45° 旋转下的极值：|dx|/√2 + |dy|/√2 组合，直接用 45° 公式
    xs, ys = [], []
    for cx in (element["from"][0], element["to"][0]):
        for cy in (element["from"][1], element["to"][1]):
            dx, dy = cx - origin[0], cy - origin[1]
            for sign in (-1, 1):
                angle = 0.7853981633974483 * sign * (1 if element["rotation"]["angle"] > 0 else -1)
                import math
                xs.append(origin[0] + dx * math.cos(angle) - dy * math.sin(angle))
                ys.append(origin[1] + dx * math.sin(angle) + dy * math.cos(angle))
    return min(xs), min(ys), max(xs), max(ys)


print("== 圆圈灯镜片（基准）==")
lenses = []
for name in ("traffic_light_c3_red.json", "traffic_light_c3_green.json", "traffic_light_c3_yellow.json"):
    for element in display_elements(os.path.join(MODEL_DIR, name)):
        f, t = element["from"], element["to"]
        center_y = (f[1] + t[1]) / 2
        lenses.append((name, center_y, f, t))
        print(f"  {name}: z {f[2]}→{t[2]} (厚 {round(t[2]-f[2],3)}), x {f[0]}→{t[0]}, y {f[1]}→{t[1]}")

print("\n== 箭头 / 数码管贴面 ==")
files = (
    glob.glob(os.path.join(MODEL_DIR, "traffic_light_c3_left_*.json"))
    + glob.glob(os.path.join(MODEL_DIR, "traffic_light_c3_right_*.json"))
    + glob.glob(os.path.join(MODEL_DIR, "traffic_light_c3_digit_*.json"))
)
bad = []
for path in sorted(files):
    plates = display_elements(path)
    zs = [(element["from"][2], element["to"][2]) for element in plates]
    boxes = [rotation_extent(element) for element in plates]
    x0 = min(b[0] for b in boxes)
    y0 = min(b[1] for b in boxes)
    x1 = max(b[2] for b in boxes)
    y1 = max(b[3] for b in boxes)
    center_y = (y0 + y1) / 2
    nearest = min(lenses, key=lambda lens: abs(lens[1] - center_y))
    ok_z = all(abs(a - 12.9) < 1e-6 and abs(b - 13.0) < 1e-6 for a, b in zs)
    print(f"  {os.path.basename(path)}: n={len(plates)} z={sorted(set(zs))} x[{round(x0,3)},{round(x1,3)}] y[{round(y0,3)},{round(y1,3)}] -> 对齐镜片({nearest[0]}, 中心y={round(nearest[1],2)})")
    if not ok_z:
        bad.append(os.path.basename(path))

print("\n错误厚度/平面的文件:", bad if bad else "无")
