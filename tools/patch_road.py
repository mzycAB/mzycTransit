import io, re

PATH = r"C:\Users\user\Desktop\5\mzycTransit-1.20.4\src\client\java\com\mzycab\mzyctransit\client\UniversalLightScreen.java"
text = io.open(PATH, "r", encoding="utf-8").read()

start = text.index("\t/** 简化路口：双向八车道")
end = text.index("\tprivate void drawSprite(")

NEW = '''\t/**
\t * 简化路口：双向八车道。车道虚线整条铺满相位框，压在路口中间也一样画出来，
\t * 这样没有选项方块的地方也能看清车道；正中是双实线。
\t */
\tprivate void drawRoad(GuiGraphics graphics, int boxX, int boxY) {
\t\tint centreX = boxX + BOX / 2;
\t\tint centreY = boxY + BOX / 2;
\t\tgraphics.fill(boxX, centreY - HALF, boxX + BOX, centreY + HALF, ASPHALT);
\t\tgraphics.fill(centreX - HALF, boxY, centreX + HALF, boxY + BOX, ASPHALT);

\t\tint dash = Math.max(4, LANE - 5);
\t\tfor (int line = 1; line < 8; line++) {
\t\t\tint offset = -HALF + line * LANE;
\t\t\tif (line == 4) {
\t\t\t\tcontinue;
\t\t\t}
\t\t\tfor (int x = boxX; x < boxX + BOX; x += LANE) {
\t\t\t\tgraphics.fill(x, centreY + offset, Math.min(x + dash, boxX + BOX), centreY + offset + 1, ROAD_MARK);
\t\t\t}
\t\t\tfor (int y = boxY; y < boxY + BOX; y += LANE) {
\t\t\t\tgraphics.fill(centreX + offset, y, centreX + offset + 1, Math.min(y + dash, boxY + BOX), ROAD_MARK);
\t\t\t}
\t\t}

\t\t// 正中双实线，横竖各一条，通到边框
\t\tgraphics.fill(boxX, centreY - 3, boxX + BOX, centreY - 2, ROAD_MARK);
\t\tgraphics.fill(boxX, centreY + 1, boxX + BOX, centreY + 2, ROAD_MARK);
\t\tgraphics.fill(centreX - 3, boxY, centreX - 2, boxY + BOX, ROAD_MARK);
\t\tgraphics.fill(centreX + 1, boxY, centreX + 2, boxY + BOX, ROAD_MARK);
\t}

'''

text = text[:start] + NEW + text[end:]
io.open(PATH, "w", encoding="utf-8").write(text)
print("road patched")
