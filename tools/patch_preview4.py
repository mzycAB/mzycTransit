import io, re

PATH = r"C:\Users\user\Desktop\5\mzycTransit-1.20.4\tools\preview_new_ui.py"
text = io.open(PATH, "r", encoding="utf-8").read()

text = text.replace("HEADER = 34", "HEADER = 58")
text = text.replace("grid_top = HEADER + 6", "grid_top = HEADER")

start = text.index("def road(box_x, box_y):")
end = text.index("def frame_rect(")

NEW = '''def road(box_x, box_y):
    cx = box_x + BOX // 2
    cy = box_y + BOX // 2
    fill(box_x, cy - HALF, box_x + BOX, cy + HALF, ASPHALT)
    fill(cx - HALF, box_y, cx + HALF, box_y + BOX, ASPHALT)
    dash = max(4, LANE - 5)
    for line in range(1, 8):
        off = -HALF + line * LANE
        if line == 4:
            continue
        x = box_x
        while x < box_x + BOX:
            fill(x, cy + off, min(x + dash, box_x + BOX), cy + off + 1, MARK)
            x += LANE
        y = box_y
        while y < box_y + BOX:
            fill(cx + off, y, cx + off + 1, min(y + dash, box_y + BOX), MARK)
            y += LANE
    fill(box_x, cy - 3, box_x + BOX, cy - 2, MARK)
    fill(box_x, cy + 1, box_x + BOX, cy + 2, MARK)
    fill(cx - 3, box_y, cx - 2, box_y + BOX, MARK)
    fill(cx + 1, box_y, cx + 2, box_y + BOX, MARK)


'''

text = text[:start] + NEW + text[end:]

# 按钮占位框
text = text.replace('''ZOOM = 3''', '''style_w, mode_w, offset_w = 60, 60, 86
style_x = WIDTH - 4 - style_w
mode_x = style_x - 4 - mode_w
rows = [(mode_x, 14, mode_w, 18), (style_x, 14, style_w, 18), (style_x + style_w - offset_w, 36, offset_w, 18)]
for bx, by, bw, bh in rows:
    frame_rect(bx, by, bw, bh, (200, 200, 200))
    fill(bx + 1, by + 1, bx + bw - 1, by + bh - 1, (70, 70, 70))

ZOOM = 3''')

io.open(PATH, "w", encoding="utf-8").write(text)
print("preview4 patched")
