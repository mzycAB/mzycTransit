import json
import os
import re

ROOT = r"C:\Users\user\Desktop\5\mzycTransit-1.20.4"
ASSETS = os.path.join(ROOT, "src", "main", "resources", "assets", "mzyctransit")
JAVA = os.path.join(ROOT, "src", "main", "java", "com", "mzycab", "mzyctransit", "MzycTransit.java")

block_ids = re.findall(r'register\("([^"]+)"', open(JAVA, encoding="utf-8").read())

missing_states = []
missing_models = []
missing_items = []

for bid in block_ids:
    if not os.path.exists(os.path.join(ASSETS, "blockstates", bid + ".json")):
        missing_states.append(bid)

def check_model(ref, where):
    if ":" in ref:
        ns, path = ref.split(":", 1)
        if ns != "mzyctransit":
            return
    else:
        path = ref
    target = os.path.join(ASSETS, "models", path.replace("/", os.sep) + ".json")
    if not os.path.exists(target):
        missing_models.append((where, ref))

for name in os.listdir(os.path.join(ASSETS, "blockstates")):
    data = json.load(open(os.path.join(ASSETS, "blockstates", name), encoding="utf-8"))
    if "variants" in data:
        for key, value in data["variants"].items():
            for entry in (value if isinstance(value, list) else [value]):
                check_model(entry["model"], name)
    if "multipart" in data:
        for part in data["multipart"]:
            check_model(part["apply"]["model"], name)

for name in os.listdir(os.path.join(ASSETS, "models", "item")):
    data = json.load(open(os.path.join(ASSETS, "models", "item", name), encoding="utf-8"))
    parent = data.get("parent")
    if parent:
        check_model(parent, "item/" + name)

print("block ids:", len(block_ids))
print("blockstates missing:", missing_states)
print("model refs missing:", missing_models)
print("blockstate files:", len(os.listdir(os.path.join(ASSETS, "blockstates"))))
print("item model files:", len(os.listdir(os.path.join(ASSETS, "models", "item"))))

# 解析索引方块覆盖的 (kind, display) 组合
overlay = json.load(open(os.path.join(ASSETS, "blockstates", "traffic_light_display.json"), encoding="utf-8"))
kinds = set()
combos = set()
for part in overlay["multipart"]:
    when = part["when"]
    kinds.add(when["kind"])
    combos.add((when["kind"], when["display"]))
print("overlay kinds:", sorted(kinds))
print("overlay entries:", len(overlay["multipart"]))
