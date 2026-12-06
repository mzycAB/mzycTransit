import io

PATH = r"C:\Users\user\Desktop\5\mzycTransit-1.20.4\src\client\java\com\mzycab\mzyctransit\client\UniversalLightScreen.java"

NEW = '''\t/**
\t * 四相位总览用的图标，一律 9 像素宽、10 像素高，落在 10 像素的车道上还留一像素缝。
\t * 形状取自箭头灯的建模：左转是那道空心“〈”，直行是三角头加两像素柄，掉头右侧一道直柄。
\t */
\tprivate static final String[] SMALL_LEFT = {
\t\t\t".........",
\t\t\t".........",
\t\t\t"..##.....",
\t\t\t".###.....",
\t\t\t"#########",
\t\t\t"#########",
\t\t\t".###.....",
\t\t\t"..##.....",
\t\t\t".........",
\t\t\t"........." };

\tprivate static final String[] SMALL_STRAIGHT = {
\t\t\t"....##...",
\t\t\t"...####..",
\t\t\t"..######.",
\t\t\t".########",
\t\t\t"....##...",
\t\t\t"....##...",
\t\t\t"....##...",
\t\t\t"....##...",
\t\t\t"....##...",
\t\t\t"........." };

\t/** 掉头：右侧一道直柄通到底，左侧折两次回头指向下方。 */
\tprivate static final String[] SMALL_UTURN = {
\t\t\t".........",
\t\t\t"...######",
\t\t\t"...######",
\t\t\t"...##..##",
\t\t\t"...##..##",
\t\t\t"...##..##",
\t\t\t"...##..##",
\t\t\t"..####.##",
\t\t\t"...##..##",
\t\t\t"...##..##" };

\t/**
\t * 精简界面的左转图标（21×21）：直接取自箭头灯的建模，只取箭头本身、不带杆。
\t * 光栅化时按玩家视角转了 180°，印出来就是屏幕上看到的朝向。
\t */
\tprivate static final String[] BIG_LEFT = {
\t\t\t".....................",
\t\t\t"..............#......",
\t\t\t".............###.....",
\t\t\t"............####.....",
\t\t\t"...........####......",
\t\t\t"..........####.......",
\t\t\t".........####........",
\t\t\t"........####.........",
\t\t\t".......####..........",
\t\t\t"......####...........",
\t\t\t".....####............",
\t\t\t"......####...........",
\t\t\t".......####..........",
\t\t\t"........####.........",
\t\t\t".........####........",
\t\t\t"..........####.......",
\t\t\t"...........####......",
\t\t\t"............####.....",
\t\t\t".............###.....",
\t\t\t"..............#......",
\t\t\t"....................." };

\t/** 精简界面的直行图标（21×21）：箭头灯那两条斜边，同样空心、不带杆。 */
\tprivate static final String[] BIG_STRAIGHT = {
\t\t\t".....................",
\t\t\t".....................",
\t\t\t".....................",
\t\t\t".....................",
\t\t\t".....................",
\t\t\t"...#.............#...",
\t\t\t"..###...........###..",
\t\t\t".#####.........#####.",
\t\t\t"..#####.......#####..",
\t\t\t"...#####.....#####...",
\t\t\t"....#####...#####....",
\t\t\t".....#####.#####.....",
\t\t\t"......#########......",
\t\t\t".......#######.......",
\t\t\t"........#####........",
\t\t\t".....................",
\t\t\t".....................",
\t\t\t".....................",
\t\t\t".....................",
\t\t\t".....................",
\t\t\t"....................." };

\t/** 精简界面的掉头图标（21×21）：右柄一路直到底，左侧折两次回头向下。 */
\tprivate static final String[] BIG_UTURN = {
\t\t\t".....................",
\t\t\t".....................",
\t\t\t".....................",
\t\t\t".....###########.....",
\t\t\t".....###########.....",
\t\t\t".....##.......##.....",
\t\t\t".....##.......##.....",
\t\t\t".....##.......##.....",
\t\t\t".....##.......##.....",
\t\t\t".....##.......##.....",
\t\t\t".########.....##.....",
\t\t\t"..######......##.....",
\t\t\t"...####.......##.....",
\t\t\t"...####.......##.....",
\t\t\t"....##........##.....",
\t\t\t"..............##.....",
\t\t\t"..............##.....",
\t\t\t"..............##.....",
\t\t\t"..............##.....",
\t\t\t"..............##.....",
\t\t\t"..............##....." };

\t/** 圆圈直行模式的图标：总览里的小圆环与精简界面的大圆环，都对应圆圈灯镜。 */
\tprivate static final String[] RING_TILE = ring(10, 4.6, 3.3);
\tprivate static final String[] RING_COMPACT = ring(21, 9.5, 7.6);

\t/** 相位框右上角的指北针，随整幅相位框一起旋转。 */
\tprivate static final String[] NORTH_MARK = {
\t\t\t"...#...",
\t\t\t"..###..",
\t\t\t".#####.",
\t\t\t"...#...",
\t\t\t"...#..." };

\t/** [顺时针 90° 步数][功能][方位组] → 四相位总览的图标。 */
\tprivate static final String[][][][] SPRITES = new String[4][4][4][];
\t/** [功能] → 精简界面的图标，始终正向，不随方位旋转。 */
\tprivate static final String[][] COMPACT_SPRITES = new String[4][];
\t/** [顺时针 90° 步数] → 指北针。 */
\tprivate static final String[][] NORTH_MARKS = new String[4][];

\tstatic {
\t\tString[] right = mirrorX(SMALL_LEFT);
\t\tString[][] byFunction = { SMALL_STRAIGHT, SMALL_LEFT, right, SMALL_UTURN };
\t\tfor (int step = 0; step < 4; step++) {
\t\t\tfor (int function = 0; function < 4; function++) {
\t\t\t\tfor (int group = 0; group < 4; group++) {
\t\t\t\t\tString[] sprite = byFunction[function];
\t\t\t\t\tfor (int turn = 0; turn < GROUP_TURNS[group] + step; turn++) {
\t\t\t\t\t\tsprite = rotateCW(sprite);
\t\t\t\t\t}
\t\t\t\t\tSPRITES[step][function][group] = sprite;
\t\t\t\t}
\t\t\t}
\t\t\tString[] mark = NORTH_MARK;
\t\t\tfor (int turn = 0; turn < step; turn++) {
\t\t\t\tmark = rotateCW(mark);
\t\t\t}
\t\t\tNORTH_MARKS[step] = mark;
\t\t}

\t\tCOMPACT_SPRITES[TrafficLightPlan.Function.STRAIGHT.ordinal()] = BIG_STRAIGHT;
\t\tCOMPACT_SPRITES[TrafficLightPlan.Function.LEFT.ordinal()] = BIG_LEFT;
\t\tCOMPACT_SPRITES[TrafficLightPlan.Function.RIGHT.ordinal()] = mirrorX(BIG_LEFT);
\t\tCOMPACT_SPRITES[TrafficLightPlan.Function.UTURN.ordinal()] = BIG_UTURN;
\t}
'''

with io.open(PATH, "r", encoding="utf-8") as handle:
    lines = handle.readlines()

# 83..160 是一段（1 起），替换成 NEW
head = lines[:82]
tail = lines[160:]
with io.open(PATH, "w", encoding="utf-8") as handle:
    handle.write("".join(head) + NEW + "".join(tail))

print("ok", len(lines), len(head) + len(tail))
