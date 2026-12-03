import json, math, os

DIR = r"C:\Users\user\Desktop\5\mzycTransit-1.20.4\src\main\resources\assets\mzyctransit\models\block\display"


def load(name):
    with open(os.path.join(DIR, name), encoding="utf-8") as handle:
        return json.load(handle)


def polygon(element, sign):
    x0, y0 = element["from"][0], element["from"][1]
    x1, y1 = element["to"][0], element["to"][1]
    corners = [(x0, y0), (x1, y0), (x1, y1), (x0, y1)]
    rotation = element.get("rotation")
    if not rotation or abs(rotation.get("angle", 0.0)) < 1e-9:
        return corners
    ox, oy = rotation["origin"][0], rotation["origin"][1]
    angle = math.radians(sign * rotation["angle"])
    cos, sin = math.cos(angle), math.sin(angle)
    out = []
    for x, y in corners:
        dx, dy = x - ox, y - oy
        out.append((ox + dx * cos - dy * sin, oy + dx * sin + dy * cos))
    return out


def inside(points, x, y):
    result = False
    n = len(points)
    for i in range(n):
        x0, y0 = points[i]
        x1, y1 = points[(i + 1) % n]
        if (y0 > y) != (y1 > y):
            xin = (x1 - x0) * (y - y0) / (y1 - y0) + x0
            if x < xin:
                result = not result
    return result


def raster(elements, centre, span, step, sign):
    height = int(span / step)
    width = height
    grid = [[" "] * width for _ in range(height)]
    for element in elements:
        points = polygon(element, sign)
        xs = [p[0] for p in points]
        ys = [p[1] for p in points]
        for iy in range(height):
            wy = centre[1] + span / 2 - (iy + 0.5) * step
            if wy < min(ys) - step or wy > max(ys) + step:
                continue
            for ix in range(width):
                wx = centre[0] - span / 2 + (ix + 0.5) * step
                if wx < min(xs) - step or wx > max(xs) + step:
                    continue
                if inside(points, wx, wy):
                    grid[iy][ix] = "#"
    return ["".join(row) for row in grid]


def rot180(rows):
    return [row[::-1] for row in rows[::-1]]


for sign in (1, -1):
    model = load("left_green.json")
    rows = raster(model["elements"], (8.0, 0.0), 8.0, 0.15, sign)
    print("=== left_green angle sign %+d, 屏幕视角（模型旋转 180°）===" % sign)
    for row in rot180(rows):
        print("  |" + row + "|")

# 校验当前 straight 与本轮修正后的形状
current = load("straight_green.json")
mirrored = json.loads(json.dumps(current))
for element in mirrored["elements"]:
    low, high = element["from"][1], element["to"][1]
    element["from"][1], element["to"][1] = -high, -low
    rotation = element.get("rotation")
    if rotation:
        rotation["origin"][1] = -rotation["origin"][1]
        rotation["angle"] = -rotation["angle"]

for name, model in (("straight_green 当前", current), ("straight_green 垂直镜像后", mirrored)):
    rows = raster(model["elements"], (8.0, 0.0), 8.0, 0.15, 1)
    print("=== %s（屏幕视角）===" % name)
    for row in rot180(rows):
        print("  |" + row + "|")
