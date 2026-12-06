import io

PATH = r"C:\Users\user\Desktop\5\mzycTransit-1.20.4\src\client\java\com\mzycab\mzyctransit\client\UniversalLightScreen.java"
text = io.open(PATH, "r", encoding="utf-8").read()

OLD_DOUBLE = """\t\t// 正中双实线，同样只画在路口之外的四段
\t\tfor (int axis = 0; axis < 2; axis++) {
\t\t\tint base = axis == 0 ? centreY : centreX;
\t\t\tint lowEdge = axis == 0 ? boxY : boxX;
\t\t\tint highEdge = axis == 0 ? boxY + BOX : boxX + BOX;
\t\t\tint gapLow = axis == 0 ? northEnd : westEnd;
\t\t\tint gapHigh = axis == 0 ? southStart : eastStart;
\t\t\tfor (int shift = -3; shift <= 2; shift += 4) {
\t\t\t\tif (axis == 0) {
\t\t\t\t\tgraphics.fill(boxX, base + shift, westEnd, base + shift + 1, ROAD_MARK);
\t\t\t\t\tgraphics.fill(eastStart, base + shift, boxX + BOX, base + shift + 1, ROAD_MARK);
\t\t\t\t} else {
\t\t\t\t\tgraphics.fill(base + shift, lowEdge, base + shift + 1, gapLow, ROAD_MARK);
\t\t\t\t\tgraphics.fill(base + shift, gapHigh, base + shift + 1, highEdge, ROAD_MARK);
\t\t\t\t}
\t\t\t}
\t\t}"""

NEW_DOUBLE = """\t\t// 正中双实线，同样只画在路口之外的四段：横的两条在西段与东段，竖的两条在北段与南段
\t\tgraphics.fill(centreX - 3, boxY, centreX - 2, northEnd, ROAD_MARK);
\t\tgraphics.fill(centreX - 3, southStart, centreX - 2, boxY + BOX, ROAD_MARK);
\t\tgraphics.fill(centreX + 1, boxY, centreX + 2, northEnd, ROAD_MARK);
\t\tgraphics.fill(centreX + 1, southStart, centreX + 2, boxY + BOX, ROAD_MARK);
\t\tgraphics.fill(boxX, centreY - 3, westEnd, centreY - 2, ROAD_MARK);
\t\tgraphics.fill(eastStart, centreY - 3, boxX + BOX, centreY - 2, ROAD_MARK);
\t\tgraphics.fill(boxX, centreY + 1, westEnd, centreY + 2, ROAD_MARK);
\t\tgraphics.fill(eastStart, centreY + 1, boxX + BOX, centreY + 2, ROAD_MARK);"""

assert OLD_DOUBLE in text
text = text.replace(OLD_DOUBLE, NEW_DOUBLE)

OLD_TOP = """\t\t// 顶到按钮区下面，不再垂直居中，省出一段上边距
\t\tthis.gridTop = HEADER;"""
NEW_TOP = """\t\t// 贴着标题下方起排，把上面那段空白让给相位框
\t\tthis.gridTop = GRID_TOP;"""
assert OLD_TOP in text
text = text.replace(OLD_TOP, NEW_TOP)

OLD_CONST = """\tprivate static final int HEADER = 58;"""
NEW_CONST = """\t/** 相位框最上沿：紧贴标题下方，四相位整体上移。 */
\tprivate static final int GRID_TOP = 18;"""
assert OLD_CONST in text
text = text.replace(OLD_CONST, NEW_CONST)

# 旋转时用双倍坐标算，避免奇宽格子被 0.5 舍入带偏一像素
OLD_ROT = """\tprivate static int[] rotateTile(int x, int y, int centreX, int centreY, int steps) {
\t\tint half = TILE / 2;
\t\tint tileX = x + half;
\t\tint tileY = y + half;
\t\tfor (int step = 0; step < steps; step++) {
\t\t\tint nextX = centreX - (tileY - centreY);
\t\t\tint nextY = centreY + (tileX - centreX);
\t\t\ttileX = nextX;
\t\t\ttileY = nextY;
\t\t}
\t\treturn new int[] { tileX - half, tileY - half };
\t}"""

NEW_ROT = """\tprivate static int[] rotateTile(int x, int y, int centreX, int centreY, int steps) {
\t\t// 格子宽度是奇数，半格是 .5，直接在整数坐标里转会差一像素；
\t\t// 把坐标一律放大两倍再转，转完再折半，四次旋转严丝合缝。
\t\tint tileX2 = 2 * x + TILE;
\t\tint tileY2 = 2 * y + TILE;
\t\tint centreX2 = 2 * centreX;
\t\tint centreY2 = 2 * centreY;
\t\tfor (int step = 0; step < steps; step++) {
\t\t\tint nextX2 = centreX2 - (tileY2 - centreY2);
\t\t\tint nextY2 = centreY2 + (tileX2 - centreX2);
\t\t\ttileX2 = nextX2;
\t\t\ttileY2 = nextY2;
\t\t}
\t\treturn new int[] { (tileX2 - TILE) / 2, (tileY2 - TILE) / 2 };
\t}"""

assert OLD_ROT in text
text = text.replace(OLD_ROT, NEW_ROT)

io.open(PATH, "w", encoding="utf-8").write(text)
print("round5 patched")
