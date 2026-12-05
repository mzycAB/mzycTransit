"""生成人行红绿灯（traffic_light_r2）的上海样式灯面贴图。

做法：
1. 把原 64×64 贴图按 NEAREST 放大到 512×512（模型 UV 不变，灯面因此有了 8 倍的像素密度）；
2. 只重绘灯格 UV 区域（上下两格 + 背面同位置），画成红人 / 绿人 LED 剪影；
3. 其余灯箱、杆件像素原样保留。

输出到桌面\5，不写进模组。
"""
from pathlib import Path
import math

from PIL import Image, ImageDraw, ImageFilter

SRC = Path(r"C:\Users\user\Desktop\5\mzycTransit-1.20.4\src\main\resources\assets\mzyctransit\textures\block\traffic_light_r2.png")
OUT_DIR = Path(r"C:\Users\user\Desktop\5")

BASE = 64          # 原贴图边长
SCALE = 8          # 放大倍数 → 512
PPU = BASE * SCALE // 16   # 每 UV 单位对应的像素数（16 单位铺满贴图）

# 灯格 UV 矩形（u0, v0, u1, v1），16 单位制
CELL_RED_NORTH = (7.0, 0.0, 8.5, 1.0)
CELL_GREEN_NORTH = (7.0, 2.0, 8.5, 3.0)
CELL_RED_SOUTH = (7.0, 1.0, 8.5, 2.0)
CELL_GREEN_SOUTH = (7.0, 3.0, 8.5, 4.0)


def uv_box(box):
    x0, y0, x1, y1 = box
    return (round(x0 * PPU), round(y0 * PPU), round(x1 * PPU), round(y1 * PPU))


def person_mask(w, h, walking):
    """自绘人形图标：6 倍超采样绘制后降采样。

    整体先铺实心轮廓，再用细缝线切出手臂与躯干的分界，避免四肢糊成一团。
    红灯＝正面站立；绿灯＝侧身行走（一臂前伸、一臂后摆，一腿前跨落地、一腿后蹬抬起）。
    """
    ss = 6
    W, H = int(w * ss), int(h * ss)
    img = Image.new("L", (W, H), 0)
    d = ImageDraw.Draw(img)
    cx = w / 2.0
    arm = w * 0.068
    leg = w * 0.086

    def line(pts, width, solid=True):
        p = [(x * ss, y * ss) for x, y in pts]
        d.line(p, fill=255 if solid else 0, width=max(1, int(round(width * ss))), joint="curve")
        if solid:
            r = width * ss * 0.45
            for x, y in p:
                d.ellipse([x - r, y - r, x + r, y + r], fill=255)

    def disc(x, y, r):
        d.ellipse([(x - r) * ss, (y - r) * ss, (x + r) * ss, (y + r) * ss], fill=255)

    def poly(pts):
        d.polygon([(x * ss, y * ss) for x, y in pts], fill=255)

    if not walking:
        # ── 红人：正面站立 ──
        head_r = h * 0.120
        head_y = h * 0.145
        disc(cx, head_y, head_r)
        line([(cx, head_y + head_r * 0.65), (cx, h * 0.345)], w * 0.060)
        sy, hy = h * 0.335, h * 0.605
        poly([(cx - w * 0.150, sy), (cx + w * 0.150, sy),
              (cx + w * 0.100, hy), (cx - w * 0.100, hy)])
        # 双臂：贴外沿下垂，臂长 120%
        line([(cx - w * 0.190, sy + h * 0.005), (cx - w * 0.200, h * 0.627)], arm)
        line([(cx + w * 0.190, sy + h * 0.005), (cx + w * 0.200, h * 0.627)], arm)
        # 臂缝：只切下半段，肩部保持整体（与躯干间隙收窄一半）
        line([(cx - w * 0.153, h * 0.455), (cx - w * 0.151, h * 0.560)], 0.9, solid=False)
        line([(cx + w * 0.153, h * 0.455), (cx + w * 0.151, h * 0.560)], 0.9, solid=False)
        # 双腿
        line([(cx - w * 0.055, hy), (cx - w * 0.062, h * 0.935)], leg)
        line([(cx + w * 0.055, hy), (cx + w * 0.062, h * 0.935)], leg)
        # 脚掌
        line([(cx - w * 0.062, h * 0.950), (cx - w * 0.118, h * 0.950)], leg * 0.8)
        line([(cx + w * 0.062, h * 0.950), (cx + w * 0.118, h * 0.950)], leg * 0.8)
    else:
        # ── 绿人：与红人同形，只把画面左侧的手臂与腿各向上抬起 30° ──
        head_r = h * 0.120
        head_y = h * 0.145
        disc(cx, head_y, head_r)
        line([(cx, head_y + head_r * 0.65), (cx, h * 0.345)], w * 0.060)
        sy, hy = h * 0.335, h * 0.605
        poly([(cx - w * 0.150, sy), (cx + w * 0.150, sy),
              (cx + w * 0.100, hy), (cx - w * 0.100, hy)])

        a = math.radians(30)
        arm_t = h * 0.282     # 与红人一致的 120% 臂长
        leg_t = h * 0.345

        # 右臂：竖直下垂
        line([(cx + w * 0.190, sy + h * 0.005), (cx + w * 0.200, h * 0.627)], arm)
        # 左臂：向上抬起 30°
        line([(cx - w * 0.190, sy + h * 0.005),
              (cx - w * 0.190 - arm_t * math.sin(a), sy + h * 0.005 + arm_t * math.cos(a))], arm)
        # 臂缝
        line([(cx + w * 0.153, h * 0.455), (cx + w * 0.151, h * 0.560)], 0.9, solid=False)
        line([(cx - w * 0.160, h * 0.400), (cx - w * 0.199, h * 0.469)], 0.9, solid=False)

        # 右腿：落地
        line([(cx + w * 0.055, hy), (cx + w * 0.062, h * 0.935)], leg)
        line([(cx + w * 0.062, h * 0.950), (cx + w * 0.118, h * 0.950)], leg * 0.8)
        # 左腿：向上抬起 30°（悬空）
        line([(cx - w * 0.055, hy),
              (cx - w * 0.055 - leg_t * math.sin(a), hy + leg_t * math.cos(a))], leg)

    return img.resize((w, h), Image.LANCZOS)


def person_layer(mask, color):
    """剪影 → 灯面：主体按 mask 透明度上色。"""
    layer = Image.new("RGBA", mask.size, color + (255,))
    layer.putalpha(mask)
    return layer


def paint_cell(canvas, box, walking, color):
    x0, y0, x1, y1 = uv_box(box)
    w_px, h_px = x1 - x0, y1 - y0

    # 灯腔：近黑圆角（外框由模型自带的灯箱边框负责，这里不再描边）
    cell = Image.new("RGBA", (w_px, h_px), (0, 0, 0, 0))
    d = ImageDraw.Draw(cell)
    d.rounded_rectangle([0, 0, w_px - 1, h_px - 1], radius=max(2, w_px // 8), fill=(9, 10, 12, 255))

    ph = int(h_px * 0.90)
    pw = max(10, int(ph * 1.05))
    mask = person_mask(pw, ph, walking)
    figure = person_layer(mask, color)

    # 光晕
    halo = figure.filter(ImageFilter.GaussianBlur(2.0))
    halo_alpha = halo.split()[3].point(lambda v: int(v * 0.55))
    halo.putalpha(halo_alpha)

    ox = (w_px - pw) // 2
    oy = (h_px - ph) // 2
    cell.alpha_composite(halo, (ox, oy))
    cell.alpha_composite(figure, (ox, oy))
    canvas.alpha_composite(cell, (x0, y0))


def build(mode, out_name):
    """mode: both / red / green —— 控制哪一格点亮。"""
    base = Image.open(SRC).convert("RGBA").resize((BASE * SCALE, BASE * SCALE), Image.NEAREST)
    canvas = base.copy()

    red = (255, 58, 52)
    green = (52, 232, 122)

    if mode in ("both", "red"):
        paint_cell(canvas, CELL_RED_NORTH, False, red)
        paint_cell(canvas, CELL_RED_SOUTH, False, red)
    if mode in ("both", "green"):
        paint_cell(canvas, CELL_GREEN_NORTH, True, green)
        paint_cell(canvas, CELL_GREEN_SOUTH, True, green)

    canvas.save(OUT_DIR / out_name)


def build_small(mode, out_name):
    """64×64 版本：同样布局，分辨率回到原图，方便直接对照或塞回模组。"""
    big_name = "_tmp_512.png"
    build(mode, big_name)
    img = Image.open(OUT_DIR / big_name)
    img.resize((BASE, BASE), Image.LANCZOS).save(OUT_DIR / out_name)
    (OUT_DIR / big_name).unlink(missing_ok=True)


if __name__ == "__main__":
    build("both", "traffic_light_r2_上海样式_512.png")
    build("red", "traffic_light_r2_上海样式_红灯_512.png")
    build("green", "traffic_light_r2_上海样式_绿灯_512.png")
    build_small("both", "traffic_light_r2_上海样式_64.png")
    print("done")
