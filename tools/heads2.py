import json, math
DIR = r"C:\Users\user\Desktop\5\mzycTransit-1.20.4\src\main\resources\assets\mzyctransit\models\block\display"
def load(n):
    return json.load(open(DIR + "\\" + n + ".json", encoding="utf-8"))
def poly(e):
    x0,y0 = e["from"][0], e["from"][1]
    x1,y1 = e["to"][0], e["to"][1]
    c = [(x0,y0),(x1,y0),(x1,y1),(x0,y1)]
    r = e.get("rotation")
    if not r or abs(r.get("angle",0.0)) < 1e-9:
        return c
    ox,oy = r["origin"][0], r["origin"][1]
    a = math.radians(r["angle"]); co, si = math.cos(a), math.sin(a)
    out=[]
    for x,y in c:
        dx,dy = x-ox, y-oy
        out.append((ox+dx*co-dy*si, oy+dx*si+dy*co))
    return out
def inside(p,x,y):
    res=False; n=len(p)
    for i in range(n):
        x0,y0=p[i]; x1,y1=p[(i+1)%n]
        if (y0>y)!=(y1>y):
            xin=(x1-x0)*(y-y0)/(y1-y0)+x0
            if x<xin: res=not res
    return res
def bounds(ps):
    xs=[x for p in ps for x,y in p]; ys=[y for p in ps for x,y in p]
    return min(xs),max(xs),min(ys),max(ys)
def raster(ps, centre, span, size):
    step=span/size; g=[]
    for r in range(size):
        wy=centre[1]+span/2-(r+0.5)*step; line=[]
        for c in range(size):
            wx=centre[0]-span/2+(c+0.5)*step
            m="."
            for p in ps:
                if inside(p,wx,wy): m="#"; break
            line.append(m)
        g.append("".join(line))
    return g
def r180(rows): return [r[::-1] for r in rows[::-1]]
for name in ("left_green","straight_green"):
    d=load(name)
    ps=[poly(e) for e in d["elements"]]
    head=[ps[1],ps[2],ps[3]]
    x0,x1,y0,y1=bounds(head); span=max(x1-x0,y1-y0)+0.4
    centre=((x0+x1)/2,(y0+y1)/2)
    for size in (21,13):
        print("---",name,"head",size,"---")
        for row in r180(raster(head,centre,span,size)):
            print('  "'+row+'",')
