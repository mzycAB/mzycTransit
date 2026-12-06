"""用 traffic_light_r2.json 做一次正面正交投影，看看新灯面贴到模型上的样子。"""
import json
from pathlib import Path

from PIL import Image

ROOT = Path(r"C:\Users\user\Desktop\5\mzycTransit-1.20.4\src\main\resources\assets\mzyctransit")
TEX = Path(r"C:\Users\user\Desktop\5\traffic_light_r2_上海样式_512.png")
MODEL = ROOT / "models" / "block" / "traffic_light_r2.json"
OUT = Path(r"C:\Users\user\Desktop\5\traffic_light_r2_上海样式_模型预览.png")

PXB = 40          # 每方块像素
UV = 32           # 每 UV 单位像素（512 贴图：16 单位铺满）


def main():
    model = json.loads(MODEL.read_text(encoding="utf-8"))
    tex = Image.open(TEX).convert("RGBA")

    # 统计 x 范围，用于居中
    xs = [e["from"][0] for e in model["elements"]] + [e["to"][0] for e in model["elements"]]
    x0, x1 = min(xs), max(xs)
    w_px = int((x1 - x0) * PXB)
    h_px = int(16 * PXB)
    canvas = Image.new("RGBA", (w_px + 40, h_px + 40), (238, 238, 238, 255))

    faces = []
    for e in model["elements"]:
        f = e.get("faces", {}).get("north")
        if not f or "uv" not in f:
            continue
        fx0, fy0, fz0 = e["from"]
        fx1, fy1, fz1 = e["to"]
        u0, v0, u1, v1 = f["uv"]
        faces.append((fz0, fx0, fx1, fy0, fy1, u0, v0, u1, v1))

    # 从北往南看：z 大的先画，z 小的后画（更靠近观察者）
    faces.sort(key=lambda t: -t[0])

    for fz0, fx0, fx1, fy0, fy1, u0, v0, u1, v1 in faces:
        src = tex.crop((round(u0 * UV), round(v0 * UV), round(u1 * UV), round(v1 * UV)))
        if src.width == 0 or src.height == 0:
            continue
        dx0 = 20 + (fx0 - x0) * PXB
        dx1 = 20 + (fx1 - x0) * PXB
        dy0 = 20 + (16 - fy1) * PXB
        dy1 = 20 + (16 - fy0) * PXB
        dst = (max(1, int(round(dx1 - dx0))), max(1, int(round(dy1 - dy0))))
        patch = src.resize(dst, Image.NEAREST)
        canvas.alpha_composite(patch, (int(round(dx0)), int(round(dy0))))

    canvas.save(OUT)
    print(OUT, canvas.size)


if __name__ == "__main__":
    main()
