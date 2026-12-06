import io

PATH = r"C:\Users\user\Desktop\5\mzycTransit-1.20.4\src\client\java\com\mzycab\mzyctransit\client\UniversalLightScreen.java"

with io.open(PATH, "r", encoding="utf-8") as handle:
    text = handle.read()

old_grid = """\t\tTile hovered = null;
\t\tfor (Tile tile : this.tiles) {
\t\t\toutline(graphics, tile.x(), tile.y(), TILE, TILE, TILE_FRAME);
\t\t\tboolean hover = tile.contains(mouseX, mouseY, TILE);
\t\t\tif (hover) {
\t\t\t\tgraphics.fill(tile.x() + 1, tile.y() + 1,
\t\t\t\t\t\ttile.x() + TILE - 1, tile.y() + TILE - 1, TILE_HOVER);
\t\t\t\thovered = tile;
\t\t\t}
\t\t\tString[] sprite = tileSprite(tile);
\t\t\tdrawSprite(graphics, sprite, tile.x() + (TILE - sprite[0].length()) / 2,
\t\t\t\t\ttile.y() + (TILE - sprite.length) / 2, 1, ARROW_COLOUR);
\t\t}
\t\treturn hovered;"""

new_grid = """\t\tTile hovered = null;
\t\tfor (Tile tile : this.tiles) {
\t\t\tboolean hover = tile.contains(mouseX, mouseY, TILE);
\t\t\tif (hover) {
\t\t\t\tgraphics.fill(tile.x(), tile.y(), tile.x() + TILE, tile.y() + TILE, TILE_HOVER);
\t\t\t\thovered = tile;
\t\t\t}
\t\t\tString[] sprite = tileSprite(tile);
\t\t\tdrawSprite(graphics, sprite, tile.x() + (TILE - sprite[0].length()) / 2,
\t\t\t\t\ttile.y() + (TILE - sprite.length) / 2, 1, ARROW_COLOUR);
\t\t}
\t\treturn hovered;"""

old_compact = """\t\t\tString[] sprite = tileSprite(tile);
\t\t\tdrawSprite(graphics, sprite,
\t\t\t\t\ttile.x() + (COMPACT_TILE - sprite[0].length() * COMPACT_SCALE) / 2,
\t\t\t\t\ttile.y() + (COMPACT_TILE - sprite.length * COMPACT_SCALE) / 2,
\t\t\t\t\tCOMPACT_SCALE, ARROW_COLOUR);"""

new_compact = """\t\t\tString[] sprite = tileSprite(tile);
\t\t\tdrawSprite(graphics, sprite,
\t\t\t\t\ttile.x() + (COMPACT_TILE - sprite[0].length()) / 2,
\t\t\t\t\ttile.y() + (COMPACT_TILE - sprite.length) / 2,
\t\t\t\t\t1, ARROW_COLOUR);"""

old_sprite = """\t/** 直行在圆圈模式下换成空心圆环，其余一律用像素箭头。 */
\tprivate String[] tileSprite(Tile tile) {
\t\tif (tile.function() == TrafficLightPlan.Function.STRAIGHT && straightStyle == StraightStyle.CIRCLE) {
\t\t\treturn CIRCLE_RING;
\t\t}
\t\treturn SPRITES[viewMode == ViewMode.COMPACT ? 0 : this.frameSteps]
\t\t\t\t[tile.function().ordinal()][tile.group()];
\t}"""

new_sprite = """\t/** 直行在圆圈模式下换成空心圆环，其余一律用像素箭头。 */
\tprivate String[] tileSprite(Tile tile) {
\t\tboolean straight = tile.function() == TrafficLightPlan.Function.STRAIGHT;
\t\tif (viewMode == ViewMode.COMPACT) {
\t\t\tif (straight && straightStyle == StraightStyle.CIRCLE) {
\t\t\t\treturn RING_COMPACT;
\t\t\t}
\t\t\treturn COMPACT_SPRITES[tile.function().ordinal()];
\t\t}
\t\tif (straight && straightStyle == StraightStyle.CIRCLE) {
\t\t\treturn RING_TILE;
\t\t}
\t\treturn SPRITES[this.frameSteps][tile.function().ordinal()][tile.group()];
\t}"""

for old, new in ((old_grid, new_grid), (old_compact, new_compact), (old_sprite, new_sprite)):
    if old not in text:
        print("MISS block")
    text = text.replace(old, new)

with io.open(PATH, "w", encoding="utf-8") as handle:
    handle.write(text)
print("done")
