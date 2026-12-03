import json
p = r"src\main\resources\assets\mzyctransit\models\block\traffic_light_c3_left_green.json"
d = json.load(open(p, encoding="utf-8"))
els = d["elements"]
print("rotated:", sum(1 for e in els if e.get("rotation")))
for e in els[:5]:
    print(e["from"], e["to"], e.get("rotation"))
# rasterize: x 0..16 step .5, y -8..8 step .5 overhang test
xs=[e["from"][0] for e in els]+[e["to"][0] for e in els]
ys=[e["from"][1] for e in els]+[e["to"][1] for e in els]
print("x range", min(xs), max(xs), "y", min(ys), max(ys))
