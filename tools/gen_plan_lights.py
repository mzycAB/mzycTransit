import json
import os

ASSETS = r"C:\Users\user\Desktop\5\mzycTransit-1.20.4\src\main\resources\assets\mzyctransit"
BLOCKSTATES = os.path.join(ASSETS, "blockstates")
ITEM_MODELS = os.path.join(ASSETS, "models", "item")

SHELL_MODEL = "mzyctransit:block/traffic_light_c3"
FACINGS = [("north", None), ("east", 90), ("south", 180), ("west", 270)]
FUNCTIONS = ["straight", "left", "right", "uturn"]
AXES = ["ns", "ew"]
PRESETS = [1, 2, 3, 4]

# 相位表里没有绿灯段的组合不注册（相位 1 无左转/调头，相位 2 无东西左转/调头，相位 3 无南北左转/调头）
NO_PHASE = set()

ITEM_PARENT = {
    "straight": "mzyctransit:block/traffic_light_c3_red",
    "left": "mzyctransit:block/traffic_light_c3_left_yellow",
    "uturn": "mzyctransit:block/traffic_light_c3_left_yellow",
    "right": "mzyctransit:block/traffic_light_c3_right_yellow",
}

blockstate = {
    "multipart": [
        {"when": {"facing": facing}, "apply": ({"model": SHELL_MODEL} if y is None else {"model": SHELL_MODEL, "y": y})}
        for facing, y in FACINGS
    ]
}


def dump(path, data):
    with open(path, "w", encoding="utf-8", newline="\n") as handle:
        json.dump(data, handle, ensure_ascii=False, indent=2)
        handle.write("\n")


count = 0
for preset in PRESETS:
    for axis in AXES:
        for function in FUNCTIONS:
            if (preset, axis, function) in NO_PHASE:
                continue
            name = "traffic_light_p%d_%s_%s" % (preset, function, axis)
            dump(os.path.join(BLOCKSTATES, name + ".json"), blockstate)
            dump(os.path.join(ITEM_MODELS, name + ".json"), {"parent": ITEM_PARENT[function]})
            count += 1

print("generated", count, "blocks")
