import struct
BASE = ["....#......","...##......","..##.......",".##........","###########","###########",".##........","..##.......","...##......","....#......"]
def mirror(s): return [r[::-1] for r in s]
def rot(s):
    h=len(s); w=len(s[0])
    return ["".join(s[h-1-j][i] for j in range(h)) for i in range(w)]
TURNS=[0,2,3,1]
FUNC=["STRAIGHT","LEFT","RIGHT","UTURN"]
right=mirror(BASE); straight=rot(BASE); uturn=rot(rot(straight))
byfn=[straight,BASE,right,uturn]
SPR=[]
for f in range(4):
    row=[]
    for g in range(4):
        s=byfn[f]
        for _ in range(TURNS[g]): s=rot(s)
        row.append(s)
    SPR.append(row)

W,H=700,760
buf=bytearray(b"\x00"*(W*H*3))
def fill(x1,y1,x2,y2,c):
    for y in range(max(0,y1),min(H,y2)):
        base=y*W*3
        for x in range(max(0,x1),min(W,x2)):
            buf[base+x*3:base+x*3+3]=bytes(c)
def outline(x,y,w,h,c):
    fill(x,y,x+w,y+1,c); fill(x,y+h-1,x+w,y+h,c); fill(x,y,x+1,y+h,c); fill(x+w-1,y,x+w,y+h,c)

BOX=148; GAP=12; HEADER=16
S=2  # 1 GUI px = 2 image px
BS=BOX*S
gl=(W-(2*BOX+GAP)*S)//2
gt=HEADER*S+8
TILE=max(12,BOX//10)
MARG=max(6,BOX//14)
SPAN=TILE*4+2*3
LABEL=8
ASPH=(56,59,63); MARK=(159,165,171); FRAME=(255,255,255); TFR=(180,180,180); HOVER=(120,120,120)

def draw_road(bx,by):
    half=max(16,BOX*24//100//4*4)*S
    lane=half//4
    cx=bx+BS//2; cy=by+BS//2
    f=cx-half; t=cx+half
    fill(bx,cy-half,bx+BS,cy+half,ASPH)
    fill(f,by,t,by+BS,ASPH)
    for line in range(1,8):
        if line==4: continue
        off=-half+line*lane
        step=14*S
        for x in range(bx,bx+BS,step):
            end=min(x+4*S,bx+BS)
            if end<=f or x>=t: fill(x,cy+off,end,cy+off+S,MARK)
        for y in range(by,by+BS,step):
            end=min(y+4*S,by+BS)
            if end<=cy-half or y>=cy+half: fill(cx+off,y,cx+off+S,end,MARK)
    fill(bx,cy-2*S,f,cy-1*S,MARK); fill(t,cy-2*S,bx+BS,cy-1*S,MARK)
    fill(bx,cy+1*S,f,cy+2*S,MARK); fill(t,cy+1*S,bx+BS,cy+2*S,MARK)
    fill(cx-2*S,by,cx-1*S,cy-half,MARK); fill(cx-2*S,cy+half,cx-1*S,by+BS,MARK)
    fill(cx+1*S,by,cx+2*S,cy-half,MARK); fill(cx+1*S,cy+half,cx+2*S,by+BS,MARK)

ORDER=[[3,1,0,2],[2,0,1,3],[2,0,1,3],[3,1,0,2]]  # 掉,左,直,右 = 3,1,0,2
for preset in range(1,5):
    bx=gl+((preset-1)%2)*(BS+GAP*S)
    by=gt+((preset-1)//2)*(BS+GAP*S)
    draw_road(bx,by)
    outline(bx,by,BS,BS,FRAME)
    for g in range(4):
        for slot in range(4):
            if g in (2,3):
                x=bx+(MARG if g==2 else BOX-MARG-TILE)*S
                y=by+(BOX-SPAN)//2*S+slot*(TILE+2)*S
            else:
                x=bx+(BOX-SPAN)//2*S+slot*(TILE+2)*S
                y=by+(MARG+LABEL if g==0 else BOX-MARG-LABEL-TILE)*S
            outline(x,y,TILE*S,TILE*S,TFR)
            sp=SPR[ORDER[g][slot]][g]
            w=len(sp[0]); h=len(sp)
            ox=x+(TILE-w)//2*S; oy=y+(TILE-h)//2*S
            for r in range(h):
                for c in range(w):
                    if sp[r][c]=="#": fill(ox+c*S,oy+r*S,ox+(c+1)*S,oy+(r+1)*S,(255,255,255))

# BMP write (24bit, bottom-up)
row_pad=(-(W*3))%4
size=54+(W*3+row_pad)*H
hdr=b"BM"+struct.pack("<IHHI",size,0,0,54)
info=struct.pack("<IiiHHIIiiII",40,W,H,1,24,0,(W*3+row_pad)*H,2835,2835,0,0)
data=bytearray()
for y in range(H-1,-1,-1):
    row=buf[y*W*3:(y+1)*W*3]
    bgra=bytearray()
    for x in range(0,len(row),3):
        bgra += bytes((row[x+2],row[x+1],row[x]))
    data += bgra + b"\x00"*row_pad
open(r"C:\Users\user\Desktop\5\ui_mock.bmp","wb").write(hdr+info+bytes(data))
print("ok")
