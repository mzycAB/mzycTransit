import struct
BASE = ["....#......","...##......","..##.......",".##........","###########","###########",".##........","..##.......","...##......","....#......"]
UT = ["...........","..########.","..########.","..##....##.","..##....##.","..##....##.","....##..##.","..#####.##.","...###..##.","....##..##."]
def mirror(s): return [r[::-1] for r in s]
def rot(s):
    h=len(s); w=len(s[0])
    return ["".join(s[h-1-j][i] for j in range(h)) for i in range(w)]
TURNS=[0,2,3,1]
byfn=[rot(BASE),BASE,mirror(BASE),UT]
SPR=[]
for f in range(4):
    row=[]
    for g in range(4):
        s=byfn[f]
        for _ in range(TURNS[g]): s=rot(s)
        row.append(s)
    SPR.append(row)
ORDER=[[3,1,0,2],[2,0,1,3],[2,0,1,3],[3,1,0,2]]
BOX=164; GAP=12; LANE=14; TILE=12; HALF=56
ASPH=(56,59,63); MARK=(159,165,171); FRAME=(255,255,255); TFR=(180,180,180)

class Canvas:
    def __init__(self,w,h):
        self.w=w; self.h=h; self.buf=bytearray(b"\x00"*(w*h*3))
    def fill(self,x1,y1,x2,y2,c):
        for y in range(max(0,y1),min(self.h,y2)):
            b=y*self.w*3
            for x in range(max(0,x1),min(self.w,x2)):
                self.buf[b+x*3:b+x*3+3]=bytes(c)
    def outline(self,x,y,w,h,c):
        self.fill(x,y,x+w,y+1,c); self.fill(x,y+h-1,x+w,y+h,c); self.fill(x,y,x+1,y+h,c); self.fill(x+w-1,y,x+w,y+h,c)
    def save(self,path):
        W,H=self.w,self.h; row_pad=(-(W*3))%4
        hdr=b"BM"+struct.pack("<IHHI",54+(W*3+row_pad)*H,0,0,54)
        info=struct.pack("<IiiHHIIiiII",40,W,H,1,24,0,(W*3+row_pad)*H,2835,2835,0,0)
        data=bytearray()
        for y in range(H-1,-1,-1):
            row=self.buf[y*W*3:(y+1)*W*3]; bgra=bytearray()
            for x in range(0,len(row),3): bgra+=bytes((row[x+2],row[x+1],row[x]))
            data+=bgra+b"\x00"*row_pad
        open(path,"wb").write(hdr+info+bytes(data))

def draw_box(cv,bx,by,S):
    B=BOX*S; cx=bx+B//2; cy=by+B//2; half=HALF*S; lane=LANE*S
    cv.fill(bx,cy-half,bx+B,cy+half,ASPH); cv.fill(cx-half,by,cx+half,by+B,ASPH)
    for line in range(1,8):
        if line==4: continue
        off=-half+line*lane
        for x in range(bx,bx+B,14*S):
            end=min(x+4*S,bx+B)
            if end<=cx-half or x>=cx+half: cv.fill(x,cy+off,end,cy+off+S,MARK)
        for y in range(by,by+B,14*S):
            end=min(y+4*S,by+B)
            if end<=cy-half or y>=cy+half: cv.fill(cx+off,y,cx+off+S,end,MARK)
    cv.fill(bx,cy-2*S,cx-half,cy-S,MARK); cv.fill(cx+half,cy-2*S,bx+B,cy-S,MARK)
    cv.fill(bx,cy+S,cx-half,cy+2*S,MARK); cv.fill(cx+half,cy+S,bx+B,cy+2*S,MARK)
    cv.fill(cx-2*S,by,cx-S,cy-half,MARK); cv.fill(cx-2*S,cy+half,cx-S,by+B,MARK)
    cv.fill(cx+S,by,cx+2*S,cy-half,MARK); cv.fill(cx+S,cy+half,cx+2*S,by+B,MARK)
    cv.outline(bx,by,B,B,FRAME)
    for g in range(4):
        for slot in range(4):
            if g==0: x=cx+slot*lane+S; y=cy-half-TILE*S-2*S
            elif g==1: x=cx-half+slot*lane+S; y=cy+half+2*S
            elif g==2: x=cx-half-TILE*S-2*S; y=cy-half+slot*lane+S
            else: x=cx+half+2*S; y=cy+slot*lane+S
            cv.outline(x,y,TILE*S,TILE*S,TFR)
            sp=SPR[ORDER[g][slot]][g]; w=len(sp[0]); h=len(sp)
            ox=x+(TILE-w)//2*S; oy=y+(TILE-h)//2*S
            for r in range(h):
                for cc in range(w):
                    if sp[r][cc]=="#": cv.fill(ox+cc*S,oy+r*S,ox+(cc+1)*S,oy+(r+1)*S,(255,255,255))

# 4 相位总览
S=2; W=2*BOX*S+GAP*S+40; H=2*BOX*S+GAP*S+50
cv=Canvas(W,H)
gl=(W-(2*BOX+GAP)*S)//2; gt=30
for p in range(1,5):
    bx=gl+((p-1)%2)*(BOX+GAP)*S; by=gt+((p-1)//2)*(BOX+GAP)*S
    draw_box(cv,bx,by,S)
cv.save(r"C:\Users\user\Desktop\5\ui_preview_full.bmp")
# 单框 4 倍
S=4; cv2=Canvas(BOX*S+20,BOX*S+20)
draw_box(cv2,10,10,S)
cv2.save(r"C:\Users\user\Desktop\5\ui_preview_zoom.bmp")
print("ok")
