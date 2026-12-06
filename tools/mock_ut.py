import struct
BASE = ["....#......","...##......","..##.......",".##........","###########","###########",".##........","..##.......","...##......","....#......"]
VAR = {
 "A": ["...........","..########.","..########.","..##....##.","..##....##.","..##....##.","..##....##.",".######.##.","..####..##.","..##....##."],
 "B": ["...........","....######.","....######.","....##..##.","....##..##.","....##..##.","....##..##.","..#####.##.","...###..##.","....##..##."],
}
def mirror(s): return [r[::-1] for r in s]
W=680;H=200;SS=8
class C:
    def __init__(s,w,h): s.w=w;s.h=h;s.b=bytearray(b"\x00"*(w*h*3))
    def fill(s,x1,y1,x2,y2,c):
        for y in range(max(0,y1),min(s.h,y2)):
            b=y*s.w*3
            for x in range(max(0,x1),min(s.w,x2)): s.b[b+x*3:b+x*3+3]=bytes(c)
    def save(s,p):
        W,H=s.w,s.h;rp=(-(W*3))%4
        hdr=b"BM"+struct.pack("<IHHI",54+(W*3+rp)*H,0,0,54)
        info=struct.pack("<IiiHHIIiiII",40,W,H,1,24,0,(W*3+rp)*H,2835,2835,0,0)
        d=bytearray()
        for y in range(H-1,-1,-1):
            row=s.b[y*W*3:(y+1)*W*3];bg=bytearray()
            for x in range(0,len(row),3): bg+=bytes((row[x+2],row[x+1],row[x]))
            d+=bg+b"\x00"*rp
        open(p,"wb").write(hdr+info+bytes(d))
cv=C(W,H)
cv.fill(0,0,W,H,(24,26,30))
x0=40
for name in ("A","B"):
    sp=VAR[name]
    for r in range(len(sp)):
        for c in range(len(sp[0])):
            if sp[r][c]=="#": cv.fill(x0+c*SS,40+r*SS,x0+(c+1)*SS,40+(r+1)*SS,(255,255,255))
    x0+=140
cv.save(r"C:\Users\user\Desktop\5\ut_compare.bmp")
print("ok")
