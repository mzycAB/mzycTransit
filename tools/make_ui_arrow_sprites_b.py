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


def bounds(elements):
    xs, ys = [], []
    for element in elements:
        for x, y in polygon(element):
            xs.append(x)
            ys.append(y)
    return min(xs), max(xs), min(ys), max(ys)


def raster(elements, centre, span, size):
    step = span / size
    grid = []
    for row in range(size):
        wy = centre[1] + span / 2 - (row + 0.5) * step
        line = []
        for column in range(size):
            wx = centre[0] - span / 2 + (column + 0.5) * step
            mark = "."
            for element in elements:
                if inside(polygon(element), wx, wy):
                    mark = "#"
                    break
            line.append(mark)
        grid.append("".join(line))
    return grid


def rot180(rows):
    return [row[::-1] for row in rows[::-1]]


def show(title, rows):
    print("--- " + title + " ---")
    for row in rot180(rows):
        print("  \"" + row + "\",")


for name, size in (("left_green", 10), ("left_green", 21), ("straight_green", 10), ("straight_green", 21)):
    model = load(name + ".json")
    x0, x1, y0, y1 = bounds(model["elements"])
    span = max(x1 - x0, y1 - y0) + 0.3
    centre = ((x0 + x1) / 2.0, (y0 + y1) / 2.0)
    print("bounds", name, round(x0, 2), round(x1, 2), round(y0, 2), round(y1, 2))
    show("%s %dx%d" % (name, size, size), raster(model["elements"], centre, span, size))
