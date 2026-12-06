"""剔除完全埋在其他实体盒子里的面（背靠背共面、方向相反，永远不可见）。

判据（保守）：
1. 被剔的面所属元素与覆盖元素都必须是轴对齐（无 element rotation）；
2. 覆盖元素必须是实心盒（三轴 lo < hi），且它的一个边界正好落在被剔面所在的平面上；
3. 覆盖元素在该平面上的截面必须完整包住被剔面的矩形；
4. 每个元素至少保留一个面，避免出现空 faces。
"""
import glob
import json
import os
import shutil

MODEL_DIR = r"C:\Users\user\Desktop\5\mzycTransit-1.20.4\src\main\resources\assets\mzyctransit\models\block"
BACKUP_DIR = r"C:\Users\user\Desktop\5\mzycTransit-1.20.4\tools\backup_models_cull"
NORMALS = {"east": (0, 1), "west": (0, -1), "up": (1, 1), "down": (1, -1), "south": (2, 1), "north": (2, -1)}


def covered(face, element, others):
    """返回能把该面完全挡住的那个覆盖元素，没有则 None。"""
    axis, sign = NORMALS[face]
    lo, hi = element["from"], element["to"]
    plane = hi[axis] if sign > 0 else lo[axis]
    rect_axes = [i for i in range(3) if i != axis]
    r0 = [lo[i] for i in rect_axes]
    r1 = [hi[i] for i in rect_axes]
    for other in others:
        if other is element or other.get("rotation"):
            continue
        olo, ohi = other["from"], other["to"]
        if any(ohi[i] <= olo[i] for i in range(3)):
            continue
        if sign > 0 and abs(olo[axis] - plane) > 1e-6:
            continue
        if sign < 0 and abs(ohi[axis] - plane) > 1e-6:
            continue
        if all(olo[i] <= r0[k] and ohi[i] >= r1[k] for k, i in enumerate(rect_axes)):
            return other
    return None


def process(path):
    data = json.load(open(path, encoding="utf-8"))
    elements = data["elements"]
    removed = 0
    for element in elements:
        if element.get("rotation"):
            continue
        faces = element.get("faces") or {}
        for face in list(faces):
            if covered(face, element, elements) is not None and len(faces) > 1:
                del faces[face]
                removed += 1
    return data, removed


if __name__ == "__main__":
    os.makedirs(BACKUP_DIR, exist_ok=True)
    targets = sorted(glob.glob(os.path.join(MODEL_DIR, "traffic_light_c3*.json"))
                     + glob.glob(os.path.join(MODEL_DIR, "traffic_light_h10.json"))
                     + glob.glob(os.path.join(MODEL_DIR, "traffic_light_r2.json")))
    before = after = 0
    for path in targets:
        name = os.path.basename(path)
        backup = os.path.join(BACKUP_DIR, name)
        if not os.path.exists(backup):
            shutil.copy2(path, backup)
        original = json.load(open(backup, encoding="utf-8"))
        before += sum(len(e.get("faces") or {}) for e in original["elements"])
        data, removed = process(path)
        after += sum(len(e.get("faces") or {}) for e in data["elements"])
        with open(path, "w", encoding="utf-8") as handle:
            json.dump(data, handle, ensure_ascii=False, separators=(",", ":"))
        print(f"{name}: 剔除 {removed} 面")
    print(f"\n总面数 {before} → {after}（-{before - after}, 减少 {(before - after) * 100 / before:.1f}%）")
