import io

PATH = r"C:\Users\user\Desktop\5\mzycTransit-1.20.4\tools\preview_new_ui.py"
text = io.open(PATH, "r", encoding="utf-8").read()

text = text.replace("BOX = 102", "BOX = 112").replace("LANE = 10", "LANE = 11").replace("TILE = 10", "TILE = 11").replace("HALF = 40", "HALF = 44")

text = text.replace("""            if group == 0:
                x = cx + slot * LANE
                y = cy - HALF - TILE
            elif group == 1:
                x = cx - HALF + slot * LANE
                y = cy + HALF
            elif group == 2:
                x = cx - HALF - TILE
                y = cy - HALF + slot * LANE
            else:
                x = cx + HALF
                y = cy + slot * LANE""", """            if group == 0:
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
                y = cy + slot * LANE""")

# 选项描边恢复
text = text.replace("""            function = GROUP_ORDER[group][slot]""", """            frame_rect(x, y, TILE, TILE, (180, 180, 180))
            function = GROUP_ORDER[group][slot]""")

text = text.replace("x += 10", "x += LANE").replace("y += 10", "y += LANE")

io.open(PATH, "w", encoding="utf-8").write(text)
print("preview patched")
