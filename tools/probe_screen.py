import json, math, os
DIR = r"C:\Users\user\Desktop\5\mzycTransit-1.20.4\src\main\resources\assets\mzyctransit\models\block\display"
def bul(n): return json.load(open(os.path.join(DIR,n+".json"),encoding="utf-8"))
def corners(e):
    x0,y0=e["from"][0],e["from"][1]; x1,y1=e["to"][0],e["to"][1]
    pts=[(x0,y0),(x1,y0),(x1,y1),(x0,y1)]
    r=e.get("rotation")
    if r and abs(r.get("angle",0.0))>1e-9:
        ox,oy=r["origin"][0],r["origin"][1]; a=math.radians(r["angle"]); c,s=math.cos(a),math.sin(a)
        pts=[(ox+(x-ox)*c-(y-oy)*s, oy+(x-ox)*s+(y-oy)*c) for x,y in pts]
    return pts
def inside(p,x,y):
    res=False; n=len(p)
    for i in range(n):
        x0,y0=p[i]; x1,y1=p[(i+1)%n]
        if (y0>y)!=(y1>y):
            xin=(x1-x0)*(y-y0)/(y1-y0)+x0
            if x<xin: res=not res
    return res
def raster(model, centre, span, size):
    ps=[corners(e) for e in model["elements"]]
    step=span/size; g=[]
    for r in range(size):
        wy=centre[1]+span/2-(r+0.5)*step
        line=[]
        for c in range(size):
            wx=centre[0]-span/2+(c+0.5)*step
            m="."
            for p in ps:
                if inside(p,wx,wy): m="#"; break
            line.append(m)
        g.append("".join(line))
    return g
def screen(rows):  # 玩家视角：模型 +x 朝左，y 朝上
    return [r[::-1] for r in rows]
for name, cy in (("straight_green",0.0),("left_green",0.0)):
    m=bul(name)
    print("---",name,"21 屏幕 ---")
    for row in screen(raster(m,(8.0,cy),7.0,21)):
        print("  "+row)
    print("---",name,"10 屏幕 ---")
    for row in screen(raster(m,(8.0,cy),7.0,10)):
        print("  "+row)
