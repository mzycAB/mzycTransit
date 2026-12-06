import json, math, os, io

DIR = r"C:\Users\user\Desktop\5\mzycTransit-1.20.4\src\main\resources\assets\mzyctransit\models\block\display"


def load(name):
    with io.open(os.path.join(DIR, name + ".json"), "r", encoding="utf-8") as handle:
        return json.load(handle)


def corners(element):
    x0, y0 = element["from"][0], element["from"][1]
    x1, y1 = element["to"][0], element["to"][1]
    result = [(x0, y0), (x1, y0), (x1, y1), (x0, y1)]
    rotation = element.get("rotation")
    if rotation and abs(rotation.get("angle", 0.0)) > 1e-9:
        ox, oy = rotation["origin"][0], rotation["origin"][1]
        angle = math.radians(rotation["angle"])
        cos, sin = math.cos(angle), math.sin(angle)
        result = [(ox + (x - ox) * cos - (y - oy) * sin, oy + (x - ox) * sin + (y - oy) * cos)
                  for x, y in result]
    return result


def rotate_about(points, centre, degrees):
    angle = math.radians(degrees)
    cos, sin = math.cos(angle), math.sin(angle)
    return [(centre[0] + (x - centre[0]) * cos - (y - centre[1]) * sin,
             centre[1] + (x - centre[0]) * sin + (y - centre[1]) * cos) for x, y in points]


def to_element(points, z, faces, angle, centre):
    """把四个角点写回一个 from/to + 绕中心旋转的元素。"""
    cos, sin = math.cos(math.radians(-angle)), math.sin(math.radians(-angle))
    unrotated = [(centre[0] + (x - centre[0]) * cos - (y - centre[1]) * sin,
                  centre[1] + (x - centre[0]) * sin + (y - centre[1]) * cos) for x, y in points]
    xs = [p[0] for p in unrotated]
    ys = [p[1] for p in unrotated]
    element = {
        "from": [round(min(xs), 4), round(min(ys), 4), z],
        "to": [round(max(xs), 4), round(max(ys), 4), z],
    }
    if abs(angle) > 1e-6:
        element["rotation"] = {
            "origin": [round(centre[0], 4), round(centre[1], 4), z],
            "axis": "z",
            "angle": round(angle, 4),
        }
    element["faces"] = faces
    return element


def centroid(points):
    return (sum(p[0] for p in points) / 4.0, sum(p[1] for p in points) / 4.0)


def normalise(angle):
    while angle > 45.0:
        angle -= 90.0
    while angle < -45.0:
        angle += 90.0
    return angle


left = load("left_green")
template = left["elements"]

built = []
for element in template:
    points = corners(element)
    spun = rotate_about(points, (8.0, 0.0), 90.0)
    angle = normalise(element.get("rotation", {}).get("angle", 0.0) + 90.0)
    built.append(to_element(spun, element["from"][2], element["faces"], angle, centroid(spun)))

for name, offset, texture in (("green", 0.0, "green"), ("yellow", 8.0, "yellow"), ("red", 16.0, "red")):
    elements = []
    for element in built:
        copy = json.loads(json.dumps(element))
        copy["from"][1] = round(copy["from"][1] + offset, 4)
        copy["to"][1] = round(copy["to"][1] + offset, 4)
        if "rotation" in copy:
            copy["rotation"]["origin"][1] = round(copy["rotation"]["origin"][1] + offset, 4)
        copy["faces"] = {"north": {"uv": [7.8, 7.8, 8.2, 8.2], "texture": "#lens"}}
        elements.append(copy)
    model = {
        "parent": "minecraft:block/block",
        "textures": {"lens": "mzyctransit:block/traffic_light_c3_lens_" + texture,
                     "particle": "mzyctransit:block/traffic_light_c3"},
        "display": left["display"],
        "elements": elements,
    }
    target = os.path.join(DIR, "straight_" + name + ".json")
    with io.open(target, "w", encoding="utf-8") as handle:
        handle.write(json.dumps(model, ensure_ascii=False, indent=2))
    print("written", target)

for element in built:
    print(element["from"], element["to"], element.get("rotation", {}).get("angle"))
