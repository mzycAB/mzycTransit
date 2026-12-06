import json
import os

ASSETS = r"C:\Users\user\Desktop\5\mzycTransit-1.20.4\src\main\resources\assets\mzyctransit"
LANG = os.path.join(ASSETS, "lang")

FUNCTIONS = ["straight", "left", "right", "uturn"]
AXES = ["ns", "ew"]
PRESETS = [1, 2, 3, 4]

# 与 gen_plan_lights.py 保持一致：没有绿灯段的组合不注册
NO_PHASE = set()

ZH_FUNCTION = {"straight": "直行", "left": "左转", "right": "右转", "uturn": "调头"}
ZH_AXIS = {"ns": "南北", "ew": "东西"}
EN_FUNCTION = {"straight": "Straight", "left": "Left-Turn", "right": "Right-Turn", "uturn": "U-Turn"}
EN_AXIS = {"ns": "N/S", "ew": "E/W"}

POLES_ZH = [
    ("bd_pole_1", "粗灰色圆杆"),
    ("bd_pole_2", "细灰色杆"),
    ("bd_pole_3", "细灰色弯杆"),
    ("bd_pole_5", "细灰色横杆"),
    ("bd_pole_7", "细灰色横臂（支架）"),
    ("bd_pole_9", "粗灰色横臂（支架）"),
    ("bd_pole_20", "粗灰色圆杆（底座）"),
    ("bd_pole_21", "粗灰色圆杆（半砖）"),
    ("white_pole_4c", "灰色横杆"),
]
POLES_EN = [
    ("bd_pole_1", "Thick Grey Pole"),
    ("bd_pole_2", "Thin Grey Pole"),
    ("bd_pole_3", "Thin Grey Bent Pole"),
    ("bd_pole_5", "Thin Grey Crossbar"),
    ("bd_pole_7", "Thin Grey Cross Arm (Bracket)"),
    ("bd_pole_9", "Thick Grey Cross Arm (Bracket)"),
    ("bd_pole_20", "Thick Grey Pole (Base)"),
    ("bd_pole_21", "Thick Grey Pole (Slab)"),
    ("white_pole_4c", "Grey Crossbar"),
]

zh = {}
en = {}
for key, name in POLES_ZH:
    zh["block.mzyctransit." + key] = name
for key, name in POLES_EN:
    en["block.mzyctransit." + key] = name

zh["block.mzyctransit.traffic_light_c3_all"] = "竖向红绿灯-全能"
en["block.mzyctransit.traffic_light_c3_all"] = "Vertical Traffic Light - Universal"
zh["block.mzyctransit.traffic_light_h10"] = "横向红绿灯"
en["block.mzyctransit.traffic_light_h10"] = "Horizontal Traffic Light"
zh["block.mzyctransit.traffic_light_r2"] = "人行红绿灯"
en["block.mzyctransit.traffic_light_r2"] = "Pedestrian Traffic Light"

for preset in PRESETS:
    for axis in AXES:
        for function in FUNCTIONS:
            if (preset, axis, function) in NO_PHASE:
                continue
            key = "block.mzyctransit.traffic_light_p%d_%s_%s" % (preset, function, axis)
            zh[key] = "竖向红绿灯-相位%d-%s-%s" % (preset, ZH_FUNCTION[function], ZH_AXIS[axis])
            en[key] = "Vertical Traffic Light - Plan %d - %s - %s" % (
                preset, EN_FUNCTION[function], EN_AXIS[axis])

zh["screen.mzyctransit.universal_light"] = "竖向红绿灯-全能"
zh["item.mzyctransit.logo"] = "mzycTransit"
en["screen.mzyctransit.universal_light"] = "Vertical Traffic Light - Universal"
en["item.mzyctransit.logo"] = "mzycTransit"
zh["itemGroup.mzyctransit"] = "mzycTransit"
en["itemGroup.mzyctransit"] = "mzycTransit"


def dump(path, data):
    with open(path, "w", encoding="utf-8", newline="\n") as handle:
        json.dump(data, handle, ensure_ascii=False, indent="\t")
        handle.write("\n")


dump(os.path.join(LANG, "zh_cn.json"), zh)
dump(os.path.join(LANG, "en_us.json"), en)
print("zh keys", len(zh), "en keys", len(en))
