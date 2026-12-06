import io

PATH = r"C:\Users\user\Desktop\5\mzycTransit-1.20.4\src\client\java\com\mzycab\mzyctransit\client\UniversalLightScreen.java"
text = io.open(PATH, "r", encoding="utf-8").read()

start = text.index("\t/**\n\t * 简化路口：双向八车道")
end = text.index("\tprivate void drawSprite(")

NEW = '''\t/**
\t * 简化路口：双向八车道。
\t *
\t * <p>路面铺成十字，四个角是空地。车道线一律实线，只画在路口之外的四段路面上，
\t * 正中路口那块（四面按钮围起来的方格）留空不画线，四角当然也没有线。</p>
\t */
\tprivate void drawRoad(GuiGraphics graphics, int boxX, int boxY) {
\t\tint centreX = boxX + BOX / 2;
\t\tint centreY = boxY + BOX / 2;
\t\tgraphics.fill(boxX, centreY - HALF, boxX + BOX, centreY + HALF, ASPHALT);
\t\tgraphics.fill(centreX - HALF, boxY, centreX + HALF, boxY + BOX, ASPHALT);

\t\tint westEnd = centreX - HALF;
\t\tint eastStart = centreX + HALF;
\t\tint northEnd = centreY - HALF;
\t\tint southStart = centreY + HALF;

\t\tfor (int line = 1; line < 8; line++) {
\t\t\tint offset = -HALF + line * LANE;
\t\t\tif (line == 4) {
\t\t\t\tcontinue;
\t\t\t}
\t\t\t// 横向车道线：西段与东段
\t\t\tgraphics.fill(boxX, centreY + offset, westEnd, centreY + offset + 1, ROAD_MARK);
\t\t\tgraphics.fill(eastStart, centreY + offset, boxX + BOX, centreY + offset + 1, ROAD_MARK);
\t\t\t// 纵向车道线：北段与南段
\t\t\tgraphics.fill(centreX + offset, boxY, centreX + offset + 1, northEnd, ROAD_MARK);
\t\t\tgraphics.fill(centreX + offset, southStart, centreX + offset + 1, boxY + BOX, ROAD_MARK);
\t\t}

\t\t// 正中双实线，同样只画在路口之外的四段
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
\t\t}
\t}

'''

text = text[:start] + NEW + text[end:]
io.open(PATH, "w", encoding="utf-8").write(text)
print("road arms only")
