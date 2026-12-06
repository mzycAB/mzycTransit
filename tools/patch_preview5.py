import io

PATH = r"C:\Users\user\Desktop\5\mzycTransit-1.20.4\tools\preview_new_ui.py"
text = io.open(PATH, "r", encoding="utf-8").read()

start = text.index("def road(box_x, box_y):")
end = text.index("def frame_rect(")

NEW = '''def road(box_x, box_y):
    cx = box_x + BOX // 2
    cy = box_y + BOX // 2
    fill(box_x, cy - HALF, box_x + BOX, cy + HALF, ASPHALT)
    fill(cx - HALF, box_y, cx + HALF, box_y + BOX, ASPHALT)
    for line in range(1, 8):
        off = -HALF + line * LANE
        if line == 4:
            continue
        fill(cx + off, cy - HALF, cx + off + 1, cy + HALF, MARK)
        fill(cx - HALF, cy + off, cx + HALF, cy + off + 1, MARK)
    fill(cx - 3, cy - HALF, cx - 2, cy + HALF, MARK)
    fill(cx + 1, cy - HALF, cx + 2, cy + HALF, MARK)
    fill(cx - HALF, cy - 3, cx + HALF, cy - 2, MARK)
    fill(cx - HALF, cy + 1, cx + HALF, cy + 2, MARK)


'''

text = text[:start] + NEW + text[end:]
io.open(PATH, "w", encoding="utf-8").write(text)
print("preview road simplified")
