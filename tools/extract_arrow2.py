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
def grid(name, cell):
    ls=lenses(name)
    pts_all=[p for e in ls for p in corners(e)]
    x0=min(p[0] for p in pts_all); x1=max(p[0] for p in pts_all)
    y0=min(p[1] for p in pts_all); y1=max(p[1] for p in pts_all)
    # 网格对齐到 cell 的整数倍（条形中心落在格心）
    gx0=math.floor(x0/cell)-1; gx1=math.ceil(x1/cell)+1
    gy0=math.floor(y0/cell)-1; gy1=math.ceil(y1/cell)+1
    step=cell/8
    rows=[]
    for gy in range(gy1,gy0-1,-1):
        row=[]
        for gx in range(gx0,gx1):
            hit=0; tot=0
            xi=gx*cell+step/2
            while xi<(gx+1)*cell:
                yi=gy*cell+step/2
                while yi<(gy+1)*cell:
                    tot+=1
                    if any(inside(corners(e),xi,yi) for e in ls): hit+=1
                    yi+=step
                xi+=step
            frac=hit/tot if tot else 0
            row.append("#" if frac>=0.35 else ".")
        rows.append("".join(row))
    return rows, (gx0, gx1, gy0, gy1)
for cell in (0.5, 1.0):
    for name in ("traffic_light_c3_left_green","traffic_light_c3_right_green"):
        rows,b=grid(name,cell)
        print("==",name,"cell",cell,b,"%dx%d"%(len(rows[0]),len(rows)))
        for r in rows: print("   ",r)
        print("   flip:")
        for r in rows: print("   ",r[::-1])
