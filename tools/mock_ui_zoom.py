import struct
BASE = ["....#......","...##......","..##.......",".##........","###########","###########",".##........","..##.......","...##......","....#......"]
def mirror(s): return [r[::-1] for r in s]
def rot(s):
    h=len(s); w=len(s[0])
    return ["".join(s[h-1-j][i] for j in range(h)) for i in range(w)]
TURNS=[0,2,3,1]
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
W=H=620
SS=4
buf=bytearray(b"\x00"*(W*H*3))
def fill(x1,y1,x2,y2,c):
    for y in range(max(0,y1),min(H,y2)):
        b=y*W*3
        for x in range(max(0,x1),min(W,x2)):
            buf[b+x*3:b+x*3+3]=bytes(c)
BOX=148; TILE=BOX//10; MARG=BOX//14; SPAN=TILE*4+6; LABEL=8
bx=20*SS*0+ (W-BOX*SS)//2; by=(H-BOX*SS)//2
half=max(16,BOX*24//100//4*4)*SS; lane=half//4
cx=bx+BOX*SS//2; cy=by+BOX*SS//2; f=cx-half; t=cx+half
ASPH=(56,59,63); MARK=(159,165,171)
fill(bx,cy-half,bx+BOX*SS,cy+half,ASPH); fill(f,by,t,by+BOX*SS,ASPH)
for line in range(1,8):
    if line==4: continue
    off=-half+line*lane
    step=14*SS
    for x in range(bx,bx+BOX*SS,step):
        end=min(x+4*SS,bx+BOX*SS)
        if end<=f or x>=t: fill(x,cy+off,end,cy+off+SS,MARK)
    for y in range(by,by+BOX*SS,step):
        end=min(y+4*SS,by+BOX*SS)
        if end<=cy-half or y>=cy+half: fill(cx+off,y,cx+off+SS,end,MARK)
fill(bx,cy-2*SS,f,cy-SS,MARK); fill(t,cy-2*SS,bx+BOX*SS,cy-SS,MARK)
fill(bx,cy+SS,f,cy+2*SS,MARK); fill(t,cy+SS,bx+BOX*SS,cy+2*SS,MARK)
fill(cx-2*SS,by,cx-SS,cy-half,MARK); fill(cx-2*SS,cy+half,cx-SS,by+BOX*SS,MARK)
fill(cx+SS,by,cx+2*SS,cy-half,MARK); fill(cx+SS,cy+half,cx+2*SS,by+BOX*SS,MARK)
def outline(x,y,w,h,c):
    fill(x,y,x+w,y+SS,c); fill(x,y+h-SS,x+w,y+h,c); fill(x,y,x+SS,y+h,c); fill(x+w-SS,y,x+w,y+h,c)
outline(bx,by,BOX*SS,BOX*SS,(255,255,255))
ORDER=[[3,1,0,2],[2,0,1,3],[2,0,1,3],[3,1,0,2]]
for g in range(4):
    for slot in range(4):
        if g in (2,3):
            x=bx+(MARG if g==2 else BOX-MARG-TILE)*SS; y=by+(BOX-SPAN)//2*SS+slot*(TILE+2)*SS
        else:
            x=bx+(BOX-SPAN)//2*SS+slot*(TILE+2)*SS
            y=by+(MARG+LABEL if g==0 else BOX-MARG-LABEL-TILE)*SS
        outline(x,y,TILE*SS,TILE*SS,(180,180,180))
        sp=SPR[ORDER[g][slot]][g]; w=len(sp[0]); h=len(sp)
        ox=x+(TILE-w)//2*SS; oy=y+(TILE-h)//2*SS
        for r in range(h):
            for c in range(w):
                if sp[r][c]=="#": fill(ox+c*SS,oy+r*SS,ox+(c+1)*SS,oy+(r+1)*SS,(255,255,255))
row_pad=(-(W*3))%4
hdr=b"BM"+struct.pack("<IHHI",54+(W*3+row_pad)*H,0,0,54)
info=struct.pack("<IiiHHIIiiII",40,W,H,1,24,0,(W*3+row_pad)*H,2835,2835,0,0)
data=bytearray()
for y in range(H-1,-1,-1):
    row=buf[y*W*3:(y+1)*W*3]; bgra=bytearray()
    for x in range(0,len(row),3): bgra+=bytes((row[x+2],row[x+1],row[x]))
    data+=bgra+b"\x00"*row_pad
open(r"C:\Users\user\Desktop\5\ui_mock_zoom.bmp","wb").write(hdr+info+bytes(data))
print("ok")
