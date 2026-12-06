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
    west, east, north, south = cx - HALF, cx + HALF, cy - HALF, cy + HALF
    for line in range(1, 8):
        off = -HALF + line * LANE
        if line == 4:
            continue
        fill(box_x, cy + off, west, cy + off + 1, MARK)
        fill(east, cy + off, box_x + BOX, cy + off + 1, MARK)
        fill(cx + off, box_y, cx + off + 1, north, MARK)
        fill(cx + off, south, cx + off + 1, box_y + BOX, MARK)
    for shift in (-3, 2):
        fill(box_x, cy + shift, west, cy + shift + 1, MARK)
        fill(east, cy + shift, box_x + BOX, cy + shift + 1, MARK)
        fill(cx + shift, box_y, cx + shift + 1, north, MARK)
        fill(cx + shift, south, cx + shift + 1, box_y + BOX, MARK)


'''

text = text[:start] + NEW + text[end:]
io.open(PATH, "w", encoding="utf-8").write(text)
print("preview arms")
