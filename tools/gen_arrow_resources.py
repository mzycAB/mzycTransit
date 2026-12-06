import json, os, copy

BS = r"src\main\resources\assets\mzyctransit\blockstates"
ITEM = r"src\main\resources\assets\mzyctransit\models\item"
LANG = r"src\main\resources\assets\mzyctransit\lang"

# ---------- 1. display 索引方块：把所有 kind=c3 的条目克隆成 kind=straight ----------
p = os.path.join(BS, "traffic_light_display.json")
d = json.load(open(p, encoding="utf-8"))
existing = {json.dumps(e["when"], sort_keys=True) + "|" + e["apply"]["model"] for e in d["multipart"]}
added = 0
for e in list(d["multipart"]):
    if e["when"]["kind"] != "c3":
        continue
    clone = copy.deepcopy(e)
    clone["when"]["kind"] = "straight"
    if "c3_lens_" in clone["apply"]["model"]:
        clone["apply"]["model"] = clone["apply"]["model"].replace("c3_lens_", "display/straight_".replace("display/", ""))
    key = json.dumps(clone["when"], sort_keys=True) + "|" + clone["apply"]["model"]
    if key in existing:
        continue
    existing.add(key)
    d["multipart"].append(clone)
    added += 1
with open(p, "w", encoding="utf-8", newline="\n") as fh:
    json.dump(d, fh, ensure_ascii=False, indent="\t"); fh.write("\n")
print("display entries", len(d["multipart"]), "added", added)

# ---------- 2. 8 道箭头直行灯：blockstate + item model ----------
FACING = {"north": 0, "east": 90, "south": 180, "west": 270}
for preset in (1, 2, 3, 4):
    for axis in ("ns", "ew"):
        name = "traffic_light_p%d_straight_%s_arrow" % (preset, axis)
        multipart = []
        for facing, y in FACING.items():
            apply = {"model": "mzyctransit:block/traffic_light_c3"}
            if y:
                apply["y"] = y
            multipart.append({"when": {"facing": facing}, "apply": apply})
        with open(os.path.join(BS, name + ".json"), "w", encoding="utf-8", newline="\n") as fh:
            json.dump({"multipart": multipart}, fh, ensure_ascii=False, indent="\t"); fh.write("\n")
        with open(os.path.join(ITEM, name + ".json"), "w", encoding="utf-8", newline="\n") as fh:
            json.dump({"parent": "mzyctransit:block/traffic_light_c3_red"}, fh, ensure_ascii=False)
            fh.write("\n")
print("blocks generated")

# ---------- 3. lang ----------
ZH_FUNC = "箭头直行"
EN_FUNC = "Straight Arrow"
for fn, func, axismap in (("zh_cn.json", ZH_FUNC, {"ns": "南北", "ew": "东西"}),
                          ("en_us.json", EN_FUNC, {"ns": "N/S", "ew": "E/W"})):
    path = os.path.join(LANG, fn)
    data = json.load(open(path, encoding="utf-8"))
    for preset in (1, 2, 3, 4):
        for axis in ("ns", "ew"):
            key = "block.mzyctransit.traffic_light_p%d_straight_%s_arrow" % (preset, axis)
            if fn == "zh_cn.json":
                data[key] = "竖向红绿灯-相位%d-%s-%s" % (preset, func, axismap[axis])
            else:
                data[key] = "Vertical Traffic Light - Plan %d - %s - %s" % (preset, func, axismap[axis])
    with open(path, "w", encoding="utf-8", newline="\n") as fh:
        json.dump(data, fh, ensure_ascii=False, indent="\t"); fh.write("\n")
    print(fn, len(data))
