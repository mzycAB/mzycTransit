import re, math

SRC = r"C:\Users\user\Desktop\5\mzycTransit-1.20.4\src\client\java\com\mzycab\mzyctransit\client\UniversalLightScreen.java"
text = open(SRC, encoding="utf-8").read()


def sprite(name):
    m = re.search(r"String\[\] " + name + r" = \{(.*?)\};", text, re.S)
    return re.findall(r'"([.#]*)"', m.group(1))


LEFT = sprite("ARROW_LEFT")
STRAIGHT = sprite("ARROW_STRAIGHT")
UTURN = sprite("ARROW_UTURN")
NORTH = sprite("NORTH_MARK")


def mirror(rows):
    return [r[::-1] for r in rows]


def rot_cw(rows):
    h = len(rows); w = len(rows[0])
    return ["".join(rows[h - 1 - i][x] for i in range(h)) for x in range(w)]


def ring(size, outer, inner):
    c = (size - 1) / 2.0
    out = []
    for y in range(size):
        line = ""
        for x in range(size):
            d = math.hypot(x - c, y - c)
            line += "#" if inner <= d <= outer else "."
        out.append(line)
    return out


RIGHT = mirror(LEFT)
RING = ring(11, 4.9, 3.4)
GROUP_TURNS = [0, 2, 3, 1]
GROUP_ORDER = [
    ["UTURN", "LEFT", "STRAIGHT", "RIGHT"],
    ["RIGHT", "STRAIGHT", "LEFT", "UTURN"],
    ["RIGHT", "STRAIGHT", "LEFT", "UTURN"],
    ["UTURN", "LEFT", "STRAIGHT", "RIGHT"],
]
BASE = {"STRAIGHT": STRAIGHT, "LEFT": LEFT, "RIGHT": RIGHT, "UTURN": UTURN}

BOX = 164
GAP = 6
LANE = 14
TILE = 12
HALF = LANE * 4

ASPHALT = (56, 59, 63)
MARK = (159, 165, 171)
WHITE = (255, 255, 255)
TILE_FRAME = (180, 180, 180)
BG = (18, 18, 20)


def fill(img, x0, y0, x1, y1, colour):
    for y in range(max(0, y0), min(len(img), y1)):
        row = img[y]
        for x in range(max(0, x0), min(len(row), x1)):
            row[x] = colour


def draw_sprite(img, rows, ox, oy, colour=WHITE):
    for y, line in enumerate(rows):
        for x, ch in enumerate(line):
            if ch != "#":
                continue
            px, py = ox + x, oy + y
            if 0 <= py < len(img) and 0 <= px < len(img[0]):
                img[py][px] = colour


def draw_box(img, box_x, box_y, preset, rotate):
    cx = box_x + BOX // 2
    cy = box_y + BOX // 2
    fill(img, box_x, cy - HALF, box_x + BOX, cy + HALF, ASPHALT)
    fill(img, cx - HALF, box_y, cx + HALF, box_y + BOX, ASPHALT)
    for line in range(1, 8):
        offset = -HALF + line * LANE
        if line == 4:
            continue
        for x in range(box_x, box_x + BOX, 14):
            end = min(x + 4, box_x + BOX)
            if end <= cx - HALF or x >= cx + HALF:
                fill(img, x, cy + offset, end, cy + offset + 1, MARK)
        for y in range(box_y, box_y + BOX, 14):
            end = min(y + 4, box_y + BOX)
            if end <= cy - HALF or y >= cy + HALF:
                fill(img, cx + offset, y, cx + offset + 1, end, MARK)
    for dx0, dx1 in ((0, -2), (1, 2)):
        pass
    fill(img, box_x, cy - 2, cx - HALF, cy - 1, MARK)
    fill(img, cx + HALF, cy - 2, box_x + BOX, cy - 1, MARK)
    fill(img, box_x, cy + 1, cx - HALF, cy + 2, MARK)
    fill(img, cx + HALF, cy + 1, box_x + BOX, cy + 2, MARK)
    fill(img, cx - 2, box_y, cx - 1, cy - HALF, MARK)
    fill(img, cx - 2, cy + HALF, cx - 1, box_y + BOX, MARK)
    fill(img, cx + 1, box_y, cx + 2, cy - HALF, MARK)
    fill(img, cx + 1, cy + HALF, cx + 2, box_y + BOX, MARK)
    # 外框
    fill(img, box_x, box_y, box_x + BOX, box_y + 1, WHITE)
    fill(img, box_x, box_y + BOX - 1, box_x + BOX, box_y + BOX, WHITE)
    fill(img, box_x, box_y, box_x + 1, box_y + BOX, WHITE)
    fill(img, box_x + BOX - 1, box_y, box_x + BOX, box_y + BOX, WHITE)

    def rotated(x, y):
        tx = x + TILE // 2
        ty = y + TILE // 2
        for _ in range(rotate):
            tx, ty = cx - (ty - cy), cy + (tx - cx)
        return tx - TILE // 2, ty - TILE // 2

    for group in range(4):
        for slot in range(4):
            if group == 0:
                x, y = cx + slot * LANE + 1, cy - HALF - TILE - 2
            elif group == 1:
                x, y = cx - HALF + slot * LANE + 1, cy + HALF + 2
            elif group == 2:
                x, y = cx - HALF - TILE - 2, cy - HALF + slot * LANE + 1
            else:
                x, y = cx + HALF + 2, cy + slot * LANE + 1
            tx, ty = rotated(x, y)
            print('DBG', preset, rotate, group, slot, x, y, '->', tx, ty)
            function = GROUP_ORDER[group][slot]
            fill(img, tx, ty, tx + TILE, ty + 1, TILE_FRAME)
            fill(img, tx, ty + TILE - 1, tx + TILE, ty + TILE, TILE_FRAME)
            fill(img, tx, ty, tx + 1, ty + TILE, TILE_FRAME)
            fill(img, tx + TILE - 1, ty, tx + TILE, ty + TILE, TILE_FRAME)
            sprite_rows = BASE[function]
            for _ in range(GROUP_TURNS[group] + rotate):
                sprite_rows = rot_cw(sprite_rows)
            w = len(sprite_rows[0]); h = len(sprite_rows)
            draw_sprite(img, sprite_rows, tx + (TILE - w) // 2, ty + (TILE - h) // 2)

    mark = NORTH
    for _ in range(rotate):
        mark = rot_cw(mark)
    draw_sprite(img, mark, box_x + BOX - 12, box_y + 4)


W = BOX * 2 + GAP + 20
H = BOX + 20
img = [[BG for _ in range(W)] for _ in range(H)]
draw_box(img, 10, 10, 1, 0)
draw_box(img, 10 + BOX + GAP, 10, 1, 1)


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


write_bmp(r"C:\Users\user\Desktop\5\ui_rotate_preview.bmp", img, W, H)
print("ok", W, H)
