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
CELL=0.5
def grid(name):
    ls=lenses(name)
    pts_all=[p for e in ls for p in corners(e)]
    x0=min(p[0] for p in pts_all); x1=max(p[0] for p in pts_all)
    y0=min(p[1] for p in pts_all); y1=max(p[1] for p in pts_all)
    gx0=math.floor(x0/CELL)-1; gx1=math.ceil(x1/CELL)+1
    gy0=math.floor(y0/CELL)-1; gy1=math.ceil(y1/CELL)+1
    step=CELL/8
    rows=[]
    for gy in range(gy1,gy0-1,-1):
        row=[]
        for gx in range(gx0,gx1):
            hit=0; tot=0
            xi=gx*CELL+step/2
            while xi<(gx+1)*CELL:
                yi=gy*CELL+step/2
                while yi<(gy+1)*CELL:
                    tot+=1
                    if any(inside(corners(e),xi,yi) for e in ls): hit+=1
                    yi+=step
                xi+=step
            row.append("#" if tot and hit/tot>=0.35 else ".")
        rows.append("".join(row))
    return rows
def trim(rows):
    while rows and "#" not in rows[0]: rows=rows[1:]
    while rows and "#" not in rows[-1]: rows=rows[:-1]
    while rows and all(r[0]=="." for r in rows): rows=[r[1:] for r in rows]
    while rows and all(r[-1]=="." for r in rows): rows=[r[:-1] for r in rows]
    return rows
def flipx(rows): return [r[::-1] for r in rows]
def rot(rows):
    h=len(rows); w=len(rows[0])
    return ["".join(rows[h-1-j][i] for j in range(h)) for i in range(w)]
def show(title, rows):
    print("==", title, "%dx%d"%(len(rows[0]),len(rows)))
    for r in rows: print("   "+r)
base = trim(flipx(grid("traffic_light_c3_left_green")))
show("LEFT", base)
show("STRAIGHT", rot(base))
show("UTURN", rot(rot(rot(base))))
show("RIGHT", flipx(base))
print('JAVA LITERAL:')
print("\n".join('\t\t\t"%s",' % r for r in base))
