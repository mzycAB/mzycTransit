import json, math, os

DIR = r"C:\Users\user\Desktop\5\mzycTransit-1.20.4\src\main\resources\assets\mzyctransit\models\block\display"


def load(name):
    with open(os.path.join(DIR, name), encoding="utf-8") as handle:
        return json.load(handle)


def lens_centre(colour):
    model = load("c3_lens_%s.json" % colour)
    first = model["elements"][0]
    return ((first["from"][0] + first["to"][0]) / 2.0, (first["from"][1] + first["to"][1]) / 2.0,
            (first["to"][0] - first["from"][0]) / 2.0)


def polygon(element):
    x0, y0 = element["from"][0], element["from"][1]
    x1, y1 = element["to"][0], element["to"][1]
    corners = [(x0, y0), (x1, y0), (x1, y1), (x0, y1)]
    rotation = element.get("rotation")
    if not rotation or abs(rotation.get("angle", 0.0)) < 1e-9:
        return corners
    ox, oy = rotation["origin"][0], rotation["origin"][1]
    angle = math.radians(-rotation["angle"])
    cos, sin = math.cos(angle), math.sin(angle)
    out = []
    for x, y in corners:
        dx, dy = x - ox, y - oy
        out.append((ox + dx * cos - dy * sin, oy + dx * sin + dy * cos))
    return out


def rotate_point(x, y, cx, cy, angle_deg):
    angle = math.radians(angle_deg)
    cos, sin = math.cos(angle), math.sin(angle)
    dx, dy = x - cx, y - cy
    return (cx + dx * cos - dy * sin, cy + dx * sin + dy * cos)


def raster(elements, centre, angle_deg, span, step=0.1):
    rows = []
    height = int(span / step)
    width = height
    grid = [[" "] * width for _ in range(height)]
    for element in elements:
        points = [rotate_point(x, y, centre[0], centre[1], angle_deg) for x, y in polygon(element)]
        # 简单填充：对多边形做点在内部判定，用步进采样
        xs = [p[0] for p in points]
        ys = [p[1] for p in points]
        for iy in range(height):
            wy = centre[1] + span / 2 - (iy + 0.5) * step
            for ix in range(width):
                wx = centre[0] - span / 2 + (ix + 0.5) * step
                if wx < min(xs) - step or wx > max(xs) + step or wy < min(ys) - step or wy > max(ys) + step:
                    continue
                if inside(points, wx, wy):
                    grid[iy][ix] = "#"
    for row in grid:
        rows.append("".join(row))
    return rows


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


for colour in ("green", "yellow", "red"):
    centre = lens_centre(colour)
    model = load("left_%s.json" % colour)
    print("=== %s lens centre %.3f %.3f r=%.3f ===" % (colour, centre[0], centre[1], centre[2]))
    for angle in (0, 90, -90):
        rows = raster(model["elements"], centre, angle, 8.0, 0.2)
        print("angle", angle)
        for row in rows:
            print("  |" + row + "|")
