import json, math, os

DIR = r"C:\Users\user\Desktop\5\mzycTransit-1.20.4\src\main\resources\assets\mzyctransit\models\block\display"


def load(name):
    with open(os.path.join(DIR, name), encoding="utf-8") as handle:
        return json.load(handle)


def polygon(element):
    x0, y0 = element["from"][0], element["from"][1]
    x1, y1 = element["to"][0], element["to"][1]
    corners = [(x0, y0), (x1, y0), (x1, y1), (x0, y1)]
    rotation = element.get("rotation")
    if not rotation or abs(rotation.get("angle", 0.0)) < 1e-9:
        return corners
    ox, oy = rotation["origin"][0], rotation["origin"][1]
    angle = math.radians(rotation["angle"])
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


def raster(elements, centre, span, step):
    height = int(span / step)
    width = height
    grid = [[" "] * width for _ in range(height)]
    for element in elements:
        points = polygon(element)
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


for colour, centre in (("green", (8.0, 0.0)), ("yellow", (8.0, 8.0)), ("red", (8.0, 16.0))):
    model = load("straight_%s.json" % colour)
    rows = raster(model["elements"], centre, 7.0, 0.16)
    print("=== straight_%s 屏幕视角 ===" % colour)
    for row in rot180(rows):
        print("  |" + row + "|")
