"""检查圆圈灯镜片贴图：尺寸、透明区、中心行颜色、圆半径。"""
import os

from PIL import Image

TEX = r"C:\Users\user\Desktop\5\mzycTransit-1.20.4\src\main\resources\assets\mzyctransit\textures\block"

for name in ("traffic_light_c3_lens_red.png", "traffic_light_c3_lens_yellow.png", "traffic_light_c3_lens_green.png"):
    path = os.path.join(TEX, name)
    if not os.path.exists(path):
        print("missing", name)
        continue
    image = Image.open(path).convert("RGBA")
    w, h = image.size
    pixels = image.load()
    opaque = semi = 0
    for y in range(h):
        for x in range(w):
            alpha = pixels[x, y][3]
            if alpha == 0:
                continue
            if alpha == 255:
                opaque += 1
            else:
                semi += 1
    print(f"== {name} {w}x{h} opaque={opaque} semi={semi} transparent={w*h-opaque-semi}")

    cy = h // 2
    row = []
    for x in range(w):
        r, g, b, a = pixels[x, cy]
        row.append(f"{x}:({r},{g},{b},{a})")
    print("   mid row:", " ".join(row))

    # 量出中心行的不透明范围 = 直径
    xs = [x for x in range(w) if pixels[x, cy][3] > 0]
    if xs:
        print(f"   mid-row alpha span: x {min(xs)}..{max(xs)} -> 直径 {max(xs)-min(xs)+1}px, 半径 {(max(xs)-min(xs)+1)/2:.2f}px")
