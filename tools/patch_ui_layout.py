import io, re

PATH = r"C:\Users\user\Desktop\5\mzycTransit-1.20.4\src\client\java\com\mzycab\mzyctransit\client\UniversalLightScreen.java"

with io.open(PATH, "r", encoding="utf-8") as handle:
    text = handle.read()

pairs = [
    ("x = centreX + slot * LANE + 1;", "x = centreX + slot * LANE;"),
    ("y = centreY - HALF - TILE - 2;", "y = centreY - HALF - TILE;"),
    ("x = centreX - HALF + slot * LANE + 1;", "x = centreX - HALF + slot * LANE;"),
    ("y = centreY + HALF + 2;", "y = centreY + HALF;"),
    ("x = centreX - HALF - TILE - 2;", "x = centreX - HALF - TILE;"),
    ("y = centreY - HALF + slot * LANE + 1;", "y = centreY - HALF + slot * LANE;"),
    ("x = centreX + HALF + 2;", "x = centreX + HALF;"),
    ("y = centreY + slot * LANE + 1;", "y = centreY + slot * LANE;"),
]
for old, new in pairs:
    if old not in text:
        print("MISS", old)
    text = text.replace(old, new)

with io.open(PATH, "w", encoding="utf-8") as handle:
    handle.write(text)
print("done")
