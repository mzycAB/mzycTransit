import json, math
p = r"src\main\resources\assets\mzyctransit\models\block\traffic_light_c3_left_green.json"
d = json.load(open(p, encoding="utf-8"))
face = [e for e in d["elements"] if e.get("rotation") and e["from"][2] >= 12.0]
print("rotated face", len(face))
def corners(e):
    x1,y1,_=e["from"]; x2,y2,_=e["to"]
    pts=[(x1,y1),(x2,y1),(x2,y2),(x1,y2)]
    r=e.get("rotation")
    if r and r["angle"]:
        a=math.radians(r["angle"]); ox,oy,_=r["origin"]; c,s=math.cos(a),math.sin(a)
        pts=[(ox+c*(x-ox)-s*(y-oy), oy+s*(x-ox)+c*(y-oy)) for x,y in pts]
    return pts
def inside(pts,x,y):
    n=len(pts); res=False; j=n-1
    for i in range(n):
        xi,yi=pts[i]; xj,yj=pts[j]
        if ((yi>y)!=(yj>y)) and (x < (xj-xi)*(y-yi)/(yj-yi)+xi): res=not res
        j=i
    return res
for y in [4-y*0.5 for y in range(0,17)]:
    row=""
    for x in [0.5+i*0.5 for i in range(0,32)]:
        row += "#" if any(inside(corners(e),x,y) for e in face) else "."
    print("%6.1f %s"%(y,row))
