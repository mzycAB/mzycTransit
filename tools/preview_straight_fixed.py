import json, math, os, io

DIR = r"C:\Users\user\Desktop\5\mzycTransit-1.20.4\src\main\resources\assets\mzyctransit\models\block\display"
OUT = r"C:\Users\user\Desktop\5\straight_fixed.bmp"
SIZE = 128


def load(name):
    return json.load(io.open(os.path.join(DIR, name + ".json"), "r", encoding="utf-8"))


def corners(element):
    x0, y0 = element["from"][0], element["from"][1]
    x1, y1 = element["to"][0], element["to"][1]
    pts = [(x0, y0), (x1, y0), (x1, y1), (x0, y1)]
    r = element.get("rotation")
    if r and abs(r.get("angle", 0.0)) > 1e-9:
        ox, oy = r["origin"][0], r["origin"][1]
        a = math.radians(r["angle"])
        c, s = math.cos(a), math.sin(a)
        pts = [(ox + (x - ox) * c - (y - oy) * s, oy + (x - ox) * s + (y - oy) * c) for x, y in pts]
    return pts


def inside(p, x, y):
    res = False
    n = len(p)
    for i in range(n):
        x0, y0 = p[i]
        x1, y1 = p[(i + 1) % n]
        if (y0 > y) != (y1 > y):
            xin = (x1 - x0) * (y - y0) / (y1 - y0) + x0
            if x < xin:
                res = not res
    return res


COLOURS = {"green": (60, 200, 90), "yellow": (240, 200, 60), "red": (210, 60, 55)}
LENS = {0.0: (8.0, 0.0), 8.0: (8.0, 8.0), 16.0: (8.0, 16.0)}

pixels = [[(16, 16, 16)] * (SIZE * 3) for _ in range(SIZE)]

for index, (name, centre) in enumerate((("green", (8.0, 0.0)), ("yellow", (8.0, 8.0)), ("red", (8.0, 16.0)))):
    model = load("straight_" + name)
    polys = [corners(e) for e in model["elements"]]
    colour = COLOURS[name]
    for row in range(SIZE):
        wy = centre[1] + 7.0 / 2 - (row + 0.5) * (7.0 / SIZE)
        for col in range(SIZE):
            wx = centre[0] - 7.0 / 2 + (col + 0.5) * (7.0 / SIZE)
            mark = None
            for p in polys:
                if inside(p, wx, wy):
                    mark = colour
                    break
            if mark:
                x = index * SIZE + col
                pixels[row][x] = mark
    # 灯镜圆环参考
    cx = index * SIZE + SIZE // 2
    cy = SIZE // 2
    radius = 2.777 / 7.0 * SIZE
    for row in range(SIZE):
        for col in range(SIZE):
            dx = col - SIZE / 2.0
            dy = row - SIZE / 2.0
            d = math.sqrt(dx * dx + dy * dy)
            if abs(d - radius) < 0.7:
                x = index * SIZE + col
                pixels[row][x] = (90, 90, 90)

W = SIZE * 3
H = SIZE
raw = bytearray()
row_bytes = W * 3
padding = (4 - row_bytes % 4) % 4
for y in range(H - 1, -1, -1):
    for x in range(W):
        r, g, b = pixels[y][x]
        raw += bytes((b, g, r))
    raw += bytes(padding)

header = bytearray()
header += b"BM"
header += (54 + len(raw)).to_bytes(4, "little")
header += (0).to_bytes(4, "little")
header += (54).to_bytes(4, "little")
header += (40).to_bytes(4, "little")
header += W.to_bytes(4, "little")
header += H.to_bytes(4, "little")
header += (1).to_bytes(2, "little")
header += (24).to_bytes(2, "little")
header += (0).to_bytes(4, "little")
header += len(raw).to_bytes(4, "little")
header += (2835).to_bytes(4, "little")
header += (2835).to_bytes(4, "little")
header += (0).to_bytes(4, "little")
header += (0).to_bytes(4, "little")

open(OUT, "wb").write(bytes(header) + bytes(raw))
print("ok", W, H)
