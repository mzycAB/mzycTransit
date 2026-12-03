import json, collections
p = r"src\main\resources\assets\mzyctransit\blockstates\traffic_light_display.json"
d = json.load(open(p, encoding="utf-8"))
pairs = collections.Counter()
model = {}
for e in d["multipart"]:
    w = e["when"]; m = e["apply"]["model"]
    key = (w["kind"], w["display"])
    pairs[key] += 1
    model[key] = m
print("entries", len(d["multipart"]))
for k in sorted(pairs, key=lambda x: (x[0], x[1])):
    print(k, pairs[k], model[k])
