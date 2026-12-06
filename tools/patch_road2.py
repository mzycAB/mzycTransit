import io

PATH = r"C:\Users\user\Desktop\5\mzycTransit-1.20.4\src\client\java\com\mzycab\mzyctransit\client\UniversalLightScreen.java"
text = io.open(PATH, "r", encoding="utf-8").read()

start = text.index("\t/**\n\t * 简化路口：双向八车道")
end = text.index("\tprivate void drawSprite(")

NEW = '''\t/**
\t * 简化路口：双向八车道。
\t *
\t * <p>路面只铺成十字，四角没有路；车道线一律实线，并且只画在没有选项方块的正中区域，
\t * 也就是四面按钮围起来的那块路口，四角和按钮底下都不画线。</p>
\t */
\tprivate void drawRoad(GuiGraphics graphics, int boxX, int boxY) {
\t\tint centreX = boxX + BOX / 2;
\t\tint centreY = boxY + BOX / 2;
\t\tgraphics.fill(boxX, centreY - HALF, boxX + BOX, centreY + HALF, ASPHALT);
\t\tgraphics.fill(centreX - HALF, boxY, centreX + HALF, boxY + BOX, ASPHALT);

\t\tfor (int line = 1; line < 8; line++) {
\t\t\tint offset = -HALF + line * LANE;
\t\t\tif (line == 4) {
\t\t\t\tcontinue;
\t\t\t}
\t\t\tgraphics.fill(centreX + offset, centreY - HALF, centreX + offset + 1, centreY + HALF, ROAD_MARK);
\t\t\tgraphics.fill(centreX - HALF, centreY + offset, centreX + HALF, centreY + offset + 1, ROAD_MARK);
\t\t}

\t\t// 正中双实线，横竖各一组
\t\tgraphics.fill(centreX - 3, centreY - HALF, centreX - 2, centreY + HALF, ROAD_MARK);
\t\tgraphics.fill(centreX + 1, centreY - HALF, centreX + 2, centreY + HALF, ROAD_MARK);
\t\tgraphics.fill(centreX - HALF, centreY - 3, centreX + HALF, centreY - 2, ROAD_MARK);
\t\tgraphics.fill(centreX - HALF, centreY + 1, centreX + HALF, centreY + 2, ROAD_MARK);
\t}

'''

text = text[:start] + NEW + text[end:]
io.open(PATH, "w", encoding="utf-8").write(text)
print("road simplified")
