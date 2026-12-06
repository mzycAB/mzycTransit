import re, os
src = r"C:\Users\user\Desktop\5\mzycTransit-1.20.4\src\client\java\com\mzycab\mzyctransit\client\UniversalLightScreen.java"
text = open(src, encoding="utf-8").read()

def sprite(name):
    m = re.search(r"String\[\] " + name + r" = \{(.*?)\};", text, re.S)
    rows = re.findall(r'"([.#]*)"', m.group(1))
    return rows

LEFT = sprite("ARROW_LEFT")
STRAIGHT = sprite("ARROW_STRAIGHT")
UTURN = sprite("ARROW_UTURN")

def mirror(rows):
    return [r[::-1] for r in rows]
RIGHT = mirror(LEFT)

def rot(rows):
    h = len(rows); w = len(rows[0])
    return ["".join(rows[h-1-i][x] for i in range(h)) for x in range(w)]

def ring(size, outer, inner):
    c = (size - 1) / 2.0
    out = []
    for y in range(size):
        line = ""
        for x in range(size):
            d = ((x-c)**2 + (y-c)**2) ** 0.5
            line += "#" if (inner <= d <= outer) else "."
        out.append(line)
    return out

setups = [
    ("LEFT", LEFT), ("RIGHT", RIGHT), ("STRAIGHT", STRAIGHT), ("UTURN", UTURN),
    ("RING", ring(11, 4.9, 3.4)), ("STRAIGHT-rot", rot(STRAIGHT)),
]

CELL = 8
PAD = 6
W = len(setups) * (11 * CELL + PAD) + PAD
H = 11 * CELL + 2 * PAD
img = [[(20, 22, 26) for _ in range(W)] for _ in range(H)]
for idx, (name, rows) in enumerate(setups):
    ox = PAD + idx * (11 * CELL + PAD)
    oy = PAD
    for y, row in enumerate(rows):
        for x, ch in enumerate(row):
            if ch == "#":
                for dy in range(CELL):
                    for dx in range(CELL):
                        px = ox + x * CELL + dx
                        py = oy + y * CELL + dy
                        if 0 <= px < W and 0 <= py < H:
                            img[py][px] = (255, 255, 255)
    # grid lines every cell
    for y in range(len(rows) + 1):
        for dx in range(11 * CELL):
            px = ox + dx; py = oy + y * CELL
            if img[py][px] == (20, 22, 26):
                img[py][px] = (44, 48, 54)
    for x in range(11 + 1):
        for dy in range(len(rows) * CELL):
            px = ox + x * CELL; py = oy + dy
            if px < W and py < H and img[py][px] == (20, 22, 26):
                img[py][px] = (44, 48, 54)

# write BMP 24bit
def write_bmp(path, pixels, w, h):
    row_size = (w * 3 + 3) // 4 * 4
    data = bytearray()
    for y in range(h - 1, -1, -1):
        line = bytearray()
        for x in range(w):
            r, g, b = pixels[y][x]
            line += bytes((b, g, r))
        line += b"\x00" * (row_size - len(line))
        data += line
    header = bytearray()
    header += b"BM"
    header += (54 + len(data)).to_bytes(4, "little")
    header += (0).to_bytes(4, "little")
    header += (54).to_bytes(4, "little")
    header += (40).to_bytes(4, "little")
    header += w.to_bytes(4, "little")
    header += h.to_bytes(4, "little")
    header += (1).to_bytes(2, "little")
    header += (24).to_bytes(2, "little")
    header += (0).to_bytes(4, "little")
    header += len(data).to_bytes(4, "little")
    header += (2835).to_bytes(4, "little")
    header += (2835).to_bytes(4, "little")
    header += (0).to_bytes(4, "little")
    header += (0).to_bytes(4, "little")
    open(path, "wb").write(bytes(header) + bytes(data))

bmp = r"C:\Users\user\Desktop\5\ui_arrow_shapes.bmp"
write_bmp(bmp, img, W, H)
print(bmp, W, H)
for name, rows in setups:
    print(name)
    for r in rows:
        print("  " + r)
