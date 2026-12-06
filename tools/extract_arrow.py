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
def lenses(name):
    out=[]
    for e in load(name):
        for f in e.get("faces",{}).values():
            if f.get("texture")=="#lens" and e["from"][2]>12.5:
                out.append(e)
    return out
def render(name):
    ls=lenses(name)
    print("==",name,"lens elements",len(ls))
    pts_all=[p for e in ls for p in corners(e)]
    x0=math.floor(min(p[0] for p in pts_all)); x1=math.ceil(max(p[0] for p in pts_all))
    y0=math.floor(min(p[1] for p in pts_all)); y1=math.ceil(max(p[1] for p in pts_all))
    print("bounds x",x0,x1,"y",y0,y1,"size",x1-x0,y1-y0)
    step=0.05
    for gy in range(y1-1,y0-1,-1):
        row=""
        for gx in range(x0,x1):
            hit=0; tot=0
            xi=gx+step/2
            while xi<gx+1:
                yi=gy+step/2
                while yi<gy+1:
                    tot+=1
                    if any(inside(corners(e),xi,yi) for e in ls): hit+=1
                    yi+=step
                xi+=step
            frac=hit/tot if tot else 0
            row += "#" if frac>=0.45 else ("+" if frac>=0.15 else ".")
        print("%3d %s"%(gy,row))
render("traffic_light_c3_left_green")
render("traffic_light_c3_green")
render("traffic_light_c3_right_green")
