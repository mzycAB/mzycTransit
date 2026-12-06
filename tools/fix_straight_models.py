import json, os, copy

DIR = r"C:\Users\user\Desktop\5\mzycTransit-1.20.4\src\main\resources\assets\mzyctransit\models\block\display"

with open(os.path.join(DIR, "straight_green.json"), encoding="utf-8") as handle:
    base = json.load(handle)

# 垂直镜像（关于 y=0，即绿灯灯镜中心）把箭头从朝下翻正为朝上；
# 黄、红两色的模型各自平移到本色的灯镜中心（y=8、y=16），不再绕整盏灯的中心旋转。
mirrored = copy.deepcopy(base)
for element in mirrored["elements"]:
    low, high = element["from"][1], element["to"][1]
    element["from"][1], element["to"][1] = -high, -low
    rotation = element.get("rotation")
    if rotation:
        rotation["origin"][1] = -rotation["origin"][1]
        rotation["angle"] = -rotation["angle"]


def shifted(model, dy):
    out = copy.deepcopy(model)
    for element in out["elements"]:
        element["from"][1] = round(element["from"][1] + dy, 4)
        element["to"][1] = round(element["to"][1] + dy, 4)
        rotation = element.get("rotation")
        if rotation:
            rotation["origin"][1] = round(rotation["origin"][1] + dy, 4)
    return out


for colour, delta, texture in (("green", 0.0, "green"), ("yellow", 8.0, "yellow"), ("red", 16.0, "red")):
    model = shifted(mirrored, delta)
    model["textures"]["lens"] = "mzyctransit:block/traffic_light_c3_lens_%s" % texture
    path = os.path.join(DIR, "straight_%s.json" % colour)
    with open(path, "w", encoding="utf-8") as handle:
        json.dump(model, handle, ensure_ascii=False, indent=2)
        handle.write("\n")
    print(colour, [("%.2f..%.2f" % (e["from"][1], e["to"][1])) for e in model["elements"]])
