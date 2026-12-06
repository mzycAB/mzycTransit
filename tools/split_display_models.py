"""把 c3 红绿灯的显示部件（灯镜 / 箭头 / 数码管）拆成独立的薄片模型，
并把方块模型收敛成“只有外壳”的单一模型。

产物：
1. models/block/display/*.json —— 9 个只含显示部件的薄片模型（灯镜 3 + 左转 3 + 右转 3）。
2. blockstates/traffic_light_c3*.json —— 改为 variants，所有显示状态共用同一外壳模型 + 四向 y。
3. blockstates/traffic_light_display.json —— 供方块实体渲染器取用的“显示部件索引”方块，
   multipart 把 (kind, facing, display) 映射到对应的薄片模型（灯镜 + 数字各一条）。
"""
import json
import os

ASSETS = r"C:\Users\user\Desktop\5\mzycTransit-1.20.4\src\main\resources\assets\mzyctransit"
MODEL_DIR = os.path.join(ASSETS, "models", "block")
DISPLAY_DIR = os.path.join(MODEL_DIR, "display")
BLOCKSTATE_DIR = os.path.join(ASSETS, "blockstates")

SHELL_MODEL = "mzyctransit:block/traffic_light_c3"
FACING_Y = {"north": None, "east": 90, "south": 180, "west": 270}

OVERLAY_OF = {
    "mzyctransit:block/traffic_light_c3_red": "mzyctransit:block/display/c3_lens_red",
    "mzyctransit:block/traffic_light_c3_green": "mzyctransit:block/display/c3_lens_green",
    "mzyctransit:block/traffic_light_c3_yellow": "mzyctransit:block/display/c3_lens_yellow",
    "mzyctransit:block/traffic_light_c3_left_red": "mzyctransit:block/display/left_red",
    "mzyctransit:block/traffic_light_c3_left_green": "mzyctransit:block/display/left_green",
    "mzyctransit:block/traffic_light_c3_left_yellow": "mzyctransit:block/display/left_yellow",
    "mzyctransit:block/traffic_light_c3_right_red": "mzyctransit:block/display/right_red",
    "mzyctransit:block/traffic_light_c3_right_green": "mzyctransit:block/display/right_green",
    "mzyctransit:block/traffic_light_c3_right_yellow": "mzyctransit:block/display/right_yellow",
}

SOURCES = {
    "traffic_light_c3.json": "c3",
    "traffic_light_c3_ew.json": "c3",
    "traffic_light_c3_left_ns.json": "left",
    "traffic_light_c3_left_ew.json": "left",
    "traffic_light_c3_right_ns.json": "right",
    "traffic_light_c3_right_ew.json": "right",
}

DISPLAY_VALUES = ["off", "green", "yellow", "red",
                  "green_10", "green_09", "green_08", "green_07", "green_06", "green_05",
                  "green_04", "green_03", "green_02", "green_01",
                  "red_15", "red_14", "red_13", "red_12", "red_11", "red_10", "red_09",
                  "red_08", "red_07", "red_06", "red_05", "red_04", "red_03", "red_02", "red_01"]


def dump(path, data):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8") as handle:
        json.dump(data, handle, ensure_ascii=False, indent=2)
        handle.write("\n")


def build_overlay_models():
    for source, overlay in OVERLAY_OF.items():
        name = overlay.rsplit("/", 1)[-1]
        src_path = os.path.join(MODEL_DIR, source.rsplit("/", 1)[-1] + ".json")
        data = json.load(open(src_path, encoding="utf-8"))
        keep = []
        for element in data["elements"]:
            textures = {face.get("texture") for face in (element.get("faces") or {}).values()}
            if textures & {"#lens", "#seg"}:
                keep.append(element)
        data["elements"] = keep
        data["textures"] = {key: value for key, value in data["textures"].items() if key in ("lens", "seg")}
        data["textures"].setdefault("particle", "mzyctransit:block/traffic_light_c3")
        dump(os.path.join(DISPLAY_DIR, name + ".json"), data)
        print(f"overlay {name}: {len(keep)} 个薄片部件")


def build_light_blockstates(original):
    for file_name, kind in SOURCES.items():
        variants = {}
        for facing in ("north", "east", "south", "west"):
            for display in DISPLAY_VALUES:
                value = {"model": SHELL_MODEL}
                if FACING_Y[facing] is not None:
                    value["y"] = FACING_Y[facing]
                variants[f"facing={facing},display={display}"] = dict(value)
        dump(os.path.join(BLOCKSTATE_DIR, file_name), {"variants": variants})
        print(f"blockstate {file_name}: {len(variants)} 个状态 → 外壳模型")


def build_display_index(original):
    multipart = []
    seen = set()
    for file_name, kind in SOURCES.items():
        for entry in original[file_name].get("multipart", []):
            when = entry.get("when") or {}
            display = when.get("display")
            facing = when.get("facing")
            if not display or display == "off" or not facing:
                continue
            overlay = OVERLAY_OF.get(entry["apply"]["model"], entry["apply"]["model"])
            key = (kind, facing, display, overlay)
            if key in seen:
                continue
            seen.add(key)
            apply_block = {"model": overlay}
            if FACING_Y[facing] is not None:
                apply_block["y"] = FACING_Y[facing]
            multipart.append({"when": {"kind": kind, "facing": facing, "display": display},
                              "apply": apply_block})

    # 校验：每个 (kind, facing, display!=off) 至少一条
    covered = {(item["when"]["kind"], item["when"]["facing"], item["when"]["display"]) for item in multipart}
    missing = [(kind, facing, display)
               for kind in ("c3", "left", "right")
               for facing in ("north", "east", "south", "west")
               for display in DISPLAY_VALUES if display != "off"
               if (kind, facing, display) not in covered]
    dump(os.path.join(BLOCKSTATE_DIR, "traffic_light_display.json"), {"multipart": multipart})
    print(f"blockstate traffic_light_display.json: {len(multipart)} 条，缺失组合 {len(missing)} 个")
    for item in missing[:5]:
        print("   missing", item)


if __name__ == "__main__":
    original = {name: json.load(open(os.path.join(BLOCKSTATE_DIR, name), encoding="utf-8"))
                for name in SOURCES}
    build_overlay_models()
    build_light_blockstates(original)
    build_display_index(original)
