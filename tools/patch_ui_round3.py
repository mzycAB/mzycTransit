import io, re

PATH = r"C:\Users\user\Desktop\5\mzycTransit-1.20.4\src\client\java\com\mzycab\mzyctransit\client\UniversalLightScreen.java"

SPRITES = {
	"SMALL_LEFT": [
		".........",
		".........",
		"..##.....",
		".###.....",
		"#########",
		".###.....",
		"..##.....",
		".........",
		"........." ],
	"SMALL_STRAIGHT": [
		"....#....",
		"...###...",
		"..#####..",
		".#######.",
		"...##....",
		"...##....",
		"...##....",
		"...##....",
		"........." ],
	"SMALL_UTURN": [
		".........",
		"...######",
		"...######",
		"...##..##",
		"...##..##",
		"..####.##",
		"...##..##",
		"...##..##",
		"........." ],
	"BIG_LEFT": [
		".....................",
		".....................",
		".....................",
		".........#...........",
		"........###..........",
		".......####..........",
		"......####...........",
		".....####............",
		"....####.............",
		"...################..",
		"..####.############..",
		"...################..",
		"....####.............",
		".....####............",
		"......####...........",
		".......####..........",
		"........###..........",
		".........#...........",
		".....................",
		".....................",
		"....................." ],
	"BIG_STRAIGHT": [
		".....................",
		".....................",
		"..........#..........",
		".........###.........",
		"........#####........",
		".......#######.......",
		"......####.####......",
		".....###########.....",
		"....####.###.####....",
		"...####..###..####...",
		"....##...###...##....",
		".........###.........",
		".........###.........",
		".........###.........",
		".........###.........",
		".........###.........",
		".........###.........",
		".........###.........",
		".........###.........",
		".....................",
		"....................." ],
}


def array_block(name, rows):
	body = ",\n".join('\t\t\t"' + row + '"' for row in rows)
	return "\tprivate static final String[] %s = {\n%s };\n" % (name, body)


text = io.open(PATH, "r", encoding="utf-8").read()

for name, rows in SPRITES.items():
	pattern = re.compile(r"\tprivate static final String\[\] " + name + r" = \{\n.*?\{?\s*\"[.#]+\",?\s*(?:\n\t\t\t\"[.#]+\",?)* ?\};", re.S)
	replacement = array_block(name, rows)
	if not pattern.search(text):
		print("MISS", name)
	text = pattern.sub(replacement, text, count=1)

text = text.replace("private static final int BOX = 102;", "private static final int BOX = 112;")
text = text.replace("private static final int LANE = 10;", "private static final int LANE = 11;")
text = text.replace("private static final int TILE = 10;", "private static final int TILE = 11;")

text = text.replace("x = centreX + slot * LANE;", "x = centreX + slot * LANE;")
text = text.replace("y = centreY - HALF - TILE;", "y = centreY - HALF - TILE - 1;")
text = text.replace("y = centreY + HALF;", "y = centreY + HALF + 1;")
text = text.replace("x = centreX - HALF - TILE;", "x = centreX - HALF - TILE - 1;")
text = text.replace("x = centreX + HALF;", "x = centreX + HALF + 1;")

# 总览的选项恢复描边
text = text.replace("""\t\t\tboolean hover = tile.contains(mouseX, mouseY, TILE);
\t\t\tif (hover) {""", """\t\t\toutline(graphics, tile.x(), tile.y(), TILE, TILE, TILE_FRAME);
\t\t\tboolean hover = tile.contains(mouseX, mouseY, TILE);
\t\t\tif (hover) {""")

# 车道虚线间距跟着车道宽度
text = text.replace("x += 12;", "x += LANE;")
text = text.replace("y += 12;", "y += LANE;")

io.open(PATH, "w", encoding="utf-8").write(text)
print("patched")
