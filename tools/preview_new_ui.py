import io, os, re

SRC = r"C:\Users\user\Desktop\5\mzycTransit-1.20.4\src\client\java\com\mzycab\mzyctransit\client\UniversalLightScreen.java"
OUT_BMP = r"C:\Users\user\Desktop\5\ui_new_preview.bmp"
OUT_PNG = r"C:\Users\user\Desktop\5\UI新版界面预览.png"


def read_array(name):
    text = io.open(SRC, "r", encoding="utf-8").read()
    block = re.search(name + r"\s*=\s*\{(.*?)\};", text, re.S).group(1)
    rows = re.findall(r'"([.#]+)"', block)
    return rows


SMALL_LEFT = read_array("SMALL_LEFT")
SMALL_STRAIGHT = read_array("SMALL_STRAIGHT")
SMALL_UTURN = read_array("SMALL_UTURN")
BIG_LEFT = read_array("BIG_LEFT")
BIG_UTURN = read_array("BIG_UTURN")


def mirror(rows):
    return [row[::-1] for row in rows]


def rotate_cw(sprite):
    height = len(sprite)
    width = len(sprite[0])
    return ["".join(sprite[height - 1 - r][c] for r in range(height)) for c in range(width)]


SMALL_RIGHT = mirror(SMALL_LEFT)
BIG_RIGHT = mirror(BIG_LEFT)
BY_FUNCTION = [SMALL_STRAIGHT, SMALL_LEFT, SMALL_RIGHT, SMALL_UTURN]
BIG_BY_FUNCTION = [rotate_cw(BIG_LEFT), BIG_LEFT, BIG_RIGHT, BIG_UTURN]

GROUP_TURNS = [0, 2, 3, 1]
GROUP_ORDER = [(3, 1, 0, 2), (2, 0, 1, 3), (2, 0, 1, 3), (3, 1, 0, 2)]

BOX = 112
GAP = 6
HEADER = 18
LANE = 11
TILE = 11
HALF = 44

WIDTH = BOX * 2 + GAP + 24
HEIGHT = HEADER + BOX * 2 + GAP + 60

ASPHALT = (56, 59, 63)
MARK = (159, 165, 171)
FRAME = (255, 255, 255)
ARROW = (255, 255, 255)

pixels = [[(32, 32, 32)] * WIDTH for _ in range(HEIGHT)]


def fill(x0, y0, x1, y1, colour):
    for y in range(max(0, y0), min(HEIGHT, y1)):
        for x in range(max(0, x0), min(WIDTH, x1)):
            pixels[y][x] = colour


def draw_sprite(sprite, x, y):
    for row, line in enumerate(sprite):
        for col, ch in enumerate(line):
            if ch == "#":
                fill(x + col, y + row, x + col + 1, y + row + 1, ARROW)


def road(box_x, box_y):
    cx = box_x + BOX // 2
    cy = box_y + BOX // 2
    fill(box_x, cy - HALF, box_x + BOX, cy + HALF, ASPHALT)
    fill(cx - HALF, box_y, cx + HALF, box_y + BOX, ASPHALT)
    west, east, north, south = cx - HALF, cx + HALF, cy - HALF, cy + HALF
    for line in range(1, 8):
        off = -HALF + line * LANE
        if line == 4:
            continue
        fill(box_x, cy + off, west, cy + off + 1, MARK)
        fill(east, cy + off, box_x + BOX, cy + off + 1, MARK)
        fill(cx + off, box_y, cx + off + 1, north, MARK)
        fill(cx + off, south, cx + off + 1, box_y + BOX, MARK)
    for shift in (-3, 1):
        fill(box_x, cy + shift, west, cy + shift + 1, MARK)
        fill(east, cy + shift, box_x + BOX, cy + shift + 1, MARK)
        fill(cx + shift, box_y, cx + shift + 1, north, MARK)
        fill(cx + shift, south, cx + shift + 1, box_y + BOX, MARK)


def frame_rect(x, y, w, h, colour):
    fill(x, y, x + w, y + 1, colour)
    fill(x, y + h - 1, x + w, y + h, colour)
    fill(x, y, x + 1, y + h, colour)
    fill(x + w - 1, y, x + w, y + h, colour)


grid_left = (WIDTH - (BOX * 2 + GAP)) // 2
grid_top = HEADER

for preset in range(1, 5):
    box_x = grid_left + (preset - 1) % 2 * (BOX + GAP)
    box_y = grid_top + (preset - 1) // 2 * (BOX + GAP)
    road(box_x, box_y)
    frame_rect(box_x, box_y, BOX, BOX, FRAME)
    cx = box_x + BOX // 2
    cy = box_y + BOX // 2
    for group in range(4):
        for slot in range(4):
            if group == 0:
                x = cx + slot * LANE
                y = cy - HALF - TILE - 1
            elif group == 1:
                x = cx - HALF + slot * LANE
                y = cy + HALF + 1
            elif group == 2:
                x = cx - HALF - TILE - 1
                y = cy - HALF + slot * LANE
            else:
                x = cx + HALF + 1
                y = cy + slot * LANE
            frame_rect(x, y, TILE, TILE, (180, 180, 180))
            function = GROUP_ORDER[group][slot]
            sprite = BY_FUNCTION[function]
            for turn in range(GROUP_TURNS[group]):
                sprite = rotate_cw(sprite)
            draw_sprite(sprite, x + (TILE - len(sprite[0])) // 2, y + (TILE - len(sprite)) // 2)

# 精简界面预览，画在下方
compact_top = grid_top + BOX * 2 + GAP + 6
compact_tile = 26
compact_gap = 14
total = compact_tile * 4 + compact_gap * 3
left = (WIDTH - total) // 2
for index in range(4):
    x = left + index * (compact_tile + compact_gap)
    frame_rect(x, compact_top, compact_tile, compact_tile, (180, 180, 180))
    sprite = BIG_BY_FUNCTION[index]
    draw_sprite(sprite, x + (compact_tile - len(sprite[0])) // 2, compact_top + (compact_tile - len(sprite)) // 2)

style_w, mode_w, offset_w = 60, 60, 86
style_x = WIDTH - 4 - style_w
mode_x = style_x - 4 - mode_w
rows = [(mode_x, 14, mode_w, 18), (style_x, 14, style_w, 18), (style_x + style_w - offset_w, 36, offset_w, 18)]
for bx, by, bw, bh in rows:
    frame_rect(bx, by, bw, bh, (200, 200, 200))
    fill(bx + 1, by + 1, bx + bw - 1, by + bh - 1, (70, 70, 70))

ZOOM = 3
out_w = WIDTH * ZOOM
out_h = HEIGHT * ZOOM

raw = bytearray()
row_bytes = out_w * 3
padding = (4 - row_bytes % 4) % 4
for y in range(out_h - 1, -1, -1):
    source_row = pixels[y // ZOOM]
    for x in range(out_w):
        r, g, b = source_row[x // ZOOM]
        raw += bytes((b, g, r))
    raw += bytes(padding)

header = bytearray()
file_size = 54 + len(raw)
header += b"BM"
header += file_size.to_bytes(4, "little")
header += (0).to_bytes(4, "little")
header += (54).to_bytes(4, "little")
header += (40).to_bytes(4, "little")
header += out_w.to_bytes(4, "little")
header += out_h.to_bytes(4, "little")
header += (1).to_bytes(2, "little")
header += (24).to_bytes(2, "little")
header += (0).to_bytes(4, "little")
header += len(raw).to_bytes(4, "little")
header += (2835).to_bytes(4, "little")
header += (2835).to_bytes(4, "little")
header += (0).to_bytes(4, "little")
header += (0).to_bytes(4, "little")

with open(OUT_BMP, "wb") as handle:
    handle.write(bytes(header) + bytes(raw))

print("bmp", out_w, out_h)
