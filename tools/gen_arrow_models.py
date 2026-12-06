import json, os, copy, math

DISP_DIR = r"src\main\resources\assets\mzyctransit\models\block\display"
O = (8.0, 0.0)

def R(p):
    return (O[0] - (p[1] - O[1]), O[1] + (p[0] - O[0]))

def rot_pt(p, ang, org):
    a = math.radians(ang)
    dx, dy = p[0] - org[0], p[1] - org[1]
    return (org[0] + dx * math.cos(a) - dy * math.sin(a), org[1] + dx * math.sin(a) + dy * math.cos(a))

def convert(e):
    x1, y1, z1 = e["from"]; x2, y2, z2 = e["to"]
    w, h = x2 - x1, y2 - y1
    c = ((x1 + x2) / 2.0, (y1 + y2) / 2.0)
    r = e.get("rotation")
    ang = r.get("angle", 0) if r else 0
    if r and abs(ang) > 1e-6:
        org = (r["origin"][0], r["origin"][1])
        C = rot_pt(c, ang, org)
    else:
        C = c
    Cp = R(C)
    out = copy.deepcopy(e)
    if r and abs(ang) > 1e-6:
        nw, nh = h, w
        out["from"] = [round(Cp[0] - nw / 2, 4), round(Cp[1] - nh / 2, 4), z1]
        out["to"] = [round(Cp[0] + nw / 2, 4), round(Cp[1] + nh / 2, 4), z2]
        out["rotation"] = {"origin": [round(Cp[0], 4), round(Cp[1], 4), r["origin"][2]],
                           "axis": "z", "angle": -ang}
    else:
        out["from"] = [round(Cp[0] - h / 2, 4), round(Cp[1] - w / 2, 4), z1]
        out["to"] = [round(Cp[0] + h / 2, 4), round(Cp[1] + w / 2, 4), z2]
        out.pop("rotation", None)
    return out

for color in ("green", "yellow", "red"):
    src = json.load(open(os.path.join(DISP_DIR, "left_%s.json" % color), encoding="utf-8"))
    src["elements"] = [convert(e) for e in src["elements"]]
    with open(os.path.join(DISP_DIR, "straight_%s.json" % color), "w", encoding="utf-8", newline="\n") as fh:
        json.dump(src, fh, ensure_ascii=False, indent="\t"); fh.write("\n")

# 校验：栅格化 straight_green，看箭头是否朝上
d = json.load(open(os.path.join(DISP_DIR, "straight_green.json"), encoding="utf-8"))
def corners(e):
    x1, y1, _ = e["from"]; x2, y2, _ = e["to"]
    pts = [(x1, y1), (x2, y1), (x2, y2), (x1, y2)]
    r = e.get("rotation")
    if r and abs(r["angle"]) > 1e-6:
        pts = [rot_pt(p, r["angle"], (r["origin"][0], r["origin"][1])) for p in pts]
    return pts
def inside(pts, x, y):
    res = False; n = len(pts); j = n - 1
    for i in range(n):
        xi, yi = pts[i]; xj, yj = pts[j]
        if ((yi > y) != (yj > y)) and (x < (xj - xi) * (y - yi) / (yj - yi) + xi):
            res = not res
        j = i
    return res
step = 0.1
for gy in [2.8 - k * 0.5 for k in range(12)]:
    row = ""
    for gx in [5.0 + k * 0.5 for k in range(14)]:
        hit = any(inside(corners(e), gx, gy) for e in d["elements"])
        row += "#" if hit else "."
    print("%5.1f %s" % (gy, row))
