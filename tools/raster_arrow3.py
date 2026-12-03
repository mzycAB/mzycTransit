import json, math
def load(name):
    return json.load(open(r"src\main\resources\assets\mzyctransit\models\block\%s.json" % name, encoding="utf-8"))["elements"]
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
def render(name):
    els=[e for e in load(name) if e["from"][2]>=12.0]
    small=[e for e in els if (e["to"][0]-e["from"][0])*(e["to"][1]-e["from"][1]) <= 4.0]
    print("==", name, "face", len(els), "small", len(small))
    step=0.1
    grid={}
    for e in small:
        pts=corners(e)
        x1=min(p[0] for p in pts); x2=max(p[0] for p in pts)
        y1=min(p[1] for p in pts); y2=max(p[1] for p in pts)
        i=0
        xi=x1+step/2
        while xi<x2:
            yi=y1+step/2
            while yi<y2:
                if inside(pts,xi,yi): grid[(int(xi//1),int(math.floor(yi+8)))]=grid.get((int(xi//1),int(yi+8)),0)+1
                yi+=step
            xi+=step
    for gy in range(15,-1,-1):
        row=""
        for gx in range(16):
            c=grid.get((gx,gy),0)
            row += "#" if c>=(1.0/step)**2*0.45*step*step*10 else ("+" if c>0 else ".")
        print("%2d %s"%(gy-8,row))
render("traffic_light_c3_left_green")
render("traffic_light_c3_green")
