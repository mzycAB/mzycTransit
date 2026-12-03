import json, collections
def load(name):
    return json.load(open(r"src\main\resources\assets\mzyctransit\models\block\%s.json" % name, encoding="utf-8"))["elements"]
els=[e for e in load("traffic_light_c3_left_green") if e["from"][2]>=12.0]
for e in els:
    print(e["from"], e["to"], "area %.1f"%((e["to"][0]-e["from"][0])*(e["to"][1]-e["from"][1])))
