import json, collections
p = r"src\main\resources\assets\mzyctransit\models\block\traffic_light_c3_left_green.json"
d = json.load(open(p, encoding="utf-8"))
els = d["elements"]
face = [e for e in els if e["from"][2] >= 12.0 and e["to"][2] <= 14.5 and e["to"][1] <= 6 and e["from"][1] >= -6]
print("face elements", len(face))
ax = collections.Counter(e["rotation"]["axis"] for e in face if e.get("rotation"))
print(ax)
for e in face:
    if e.get("rotation"):
        print(e["from"], e["to"], e["rotation"])
