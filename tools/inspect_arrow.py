import json, collections
p = r"src\main\resources\assets\mzyctransit\models\block\traffic_light_c3_left_green.json"
d = json.load(open(p, encoding="utf-8"))
print("elements", len(d.get("elements", [])))
tex = collections.Counter()
for e in d["elements"]:
    for f in e.get("faces", {}).values():
        tex[f.get("texture")] += 1
print(tex)
# thickness stats
thin = [e for e in d["elements"] if (e["to"][2]-e["from"][2]) <= 0.2]
print("thin", len(thin))
for e in thin[:6]:
    print(e["from"], e["to"], e.get("faces"))
