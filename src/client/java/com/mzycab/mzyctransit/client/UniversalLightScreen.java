package com.mzycab.mzyctransit.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mzycab.mzyctransit.MzycTransit;
import com.mzycab.mzyctransit.block.TrafficLightPlan;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Block;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * 全能红绿灯的配置界面：四个相位框，每个框里画出简化路口，按方位摆出该相位的全部红绿灯选项。
 *
 * <p><b>布局规则：</b>上北、下南、左西、右东；每个方位组只占自己那一侧的半边路面（4 条车道），
 * 每个选项正好落在一条车道上。组内功能按“掉头、左转、直行、右转”的物理顺序排（横向从左到右，
 * 竖向从上到下）。箭头跟着方位一起转，因此每个箭头看上去都朝着该组的行驶方向。</p>
 *
 * <p><b>朝向</b>按灯面读：方块的面朝北时灯面实际朝南，界面据此显示南。三种视角模式：</p>
 * <ul>
 *   <li>始终朝北：相位框固定，顶端一排就是北出向，与方块自身朝向无关；</li>
 *   <li>跟随朝向：整幅相位框顺时针旋转，使当前这座灯灯面所朝的方向永远落在顶端；</li>
 *   <li>精简界面：中间只列当前出向的四个功能，上方标相位号，右下角“&lt;”“&gt;”翻相位。</li>
 * </ul>
 *
 * <p><b>朝向偏移</b>把灯面朝向按偏移重新解读，东西南北的坐标系随之整体转 90°。三项设置存进
 * {@code config/mzyctransit-client.json}，退出重进游戏后保持。</p>
 *
 * <p>点选某个选项即通过 {@link MzycTransit#REPLACE_LIGHT_CHANNEL} 请求服务端把这座全能红绿灯
 * 换成对应动态灯，朝向沿用这座方块的朝向，随后界面关闭，聊天栏不做任何输出。</p>
 */
public class UniversalLightScreen extends Screen {
	/** 相位框边长：4 条车道宽的路口加路侧 4 个选项，正好铺满。 */
	private static final int BOX = 112;
	private static final int BOX_GAP = 6;
	/** 相位框最上沿：紧贴标题下方，四相位整体上移。 */
	private static final int GRID_TOP = 18;
	private static final int LANE = 11;
	private static final int TILE = 11;
	/** 单侧 4 条车道，8 车道的一半。 */
	private static final int HALF = LANE * 4;
	private static final int BUTTON_HEIGHT = 18;
	private static final int BUTTON_ROW_Y = 14;
	/** 第二行按钮（朝向偏移），排在“箭头直行”下面。 */
	private static final int BUTTON_ROW2_Y = 36;

	/** 精简界面：四个大一些的选项排成一行，图标按 1:1 像素绘制。 */
	private static final int COMPACT_TILE = 26;
	private static final int COMPACT_GAP = 14;
	private static final int NAV_WIDTH = 20;
	private static final int NAV_HEIGHT = 18;

	/** 四个方位组：0 上北、1 下南、2 左西、3 右东。 */
	private static final int[] GROUP_TURNS = { 0, 2, 3, 1 };
	private static final TrafficLightPlan.Axis[] GROUP_AXIS = {
			TrafficLightPlan.Axis.NS, TrafficLightPlan.Axis.NS,
			TrafficLightPlan.Axis.EW, TrafficLightPlan.Axis.EW };

	/** 每组内从排布起点（横向为左、竖向为上）开始的功能顺序。 */
	private static final TrafficLightPlan.Function[][] GROUP_ORDER = {
			{ TrafficLightPlan.Function.UTURN, TrafficLightPlan.Function.LEFT,
					TrafficLightPlan.Function.STRAIGHT, TrafficLightPlan.Function.RIGHT },
			{ TrafficLightPlan.Function.RIGHT, TrafficLightPlan.Function.STRAIGHT,
					TrafficLightPlan.Function.LEFT, TrafficLightPlan.Function.UTURN },
			{ TrafficLightPlan.Function.RIGHT, TrafficLightPlan.Function.STRAIGHT,
					TrafficLightPlan.Function.LEFT, TrafficLightPlan.Function.UTURN },
			{ TrafficLightPlan.Function.UTURN, TrafficLightPlan.Function.LEFT,
					TrafficLightPlan.Function.STRAIGHT, TrafficLightPlan.Function.RIGHT } };

	/**
	 * 四相位总览用的图标，一律 9 像素宽、10 像素高，落在 10 像素的车道上还留一像素缝。
	 * 形状取自箭头灯的建模：左转是那道空心“〈”，直行是三角头加两像素柄，掉头右侧一道直柄。
	 */
	private static final String[] SMALL_LEFT = {
			".........",
			".........",
			"..##.....",
			".###.....",
			"#########",
			".###.....",
			"..##.....",
			".........",
			"........." };


	private static final String[] SMALL_STRAIGHT = {
			"....#....",
			"...###...",
			"..#####..",
			".#######.",
			"...##....",
			"...##....",
			"...##....",
			"...##....",
			"........." };


	/** 掉头：右侧一道直柄通到底，左侧折两次回头指向下方。 */
	private static final String[] SMALL_UTURN = {
			".........",
			"...######",
			"...######",
			"...##..##",
			"...##..##",
			"..####.##",
			"...##..##",
			"...##..##",
			"........." };


	/**
	 * 精简界面的左转图标（21×21）：直接取自箭头灯的建模，只取箭头本身、不带杆。
	 * 光栅化时按玩家视角转了 180°，印出来就是屏幕上看到的朝向。
	 */
	private static final String[] BIG_LEFT = {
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
			"....................." };


	/** 精简界面的掉头图标（21×21）：右柄一路直到底，左侧折两次回头向下。 */
	private static final String[] BIG_UTURN = {
			".....................",
			".....................",
			".....................",
			".....###########.....",
			".....###########.....",
			".....##.......##.....",
			".....##.......##.....",
			".....##.......##.....",
			".....##.......##.....",
			".....##.......##.....",
			".########.....##.....",
			"..######......##.....",
			"...####.......##.....",
			"...####.......##.....",
			"....##........##.....",
			"..............##.....",
			"..............##.....",
			"..............##.....",
			"..............##.....",
			"..............##.....",
			"..............##....." };

	/** 圆圈直行模式的图标：总览里的小圆环与精简界面的大圆环，都对应圆圈灯镜。 */
	private static final String[] RING_TILE = ring(10, 4.6, 3.3);
	private static final String[] RING_COMPACT = ring(21, 9.5, 7.6);

	/** 相位框右上角的指北针，随整幅相位框一起旋转。 */
	private static final String[] NORTH_MARK = {
			"...#...",
			"..###..",
			".#####.",
			"...#...",
			"...#..." };

	/** [顺时针 90° 步数][功能][方位组] → 四相位总览的图标。 */
	private static final String[][][][] SPRITES = new String[4][4][4][];
	/** [功能] → 精简界面的图标，始终正向，不随方位旋转。 */
	private static final String[][] COMPACT_SPRITES = new String[4][];
	/** [顺时针 90° 步数] → 指北针。 */
	private static final String[][] NORTH_MARKS = new String[4][];

	static {
		String[] right = mirrorX(SMALL_LEFT);
		String[][] byFunction = { SMALL_STRAIGHT, SMALL_LEFT, right, SMALL_UTURN };
		for (int step = 0; step < 4; step++) {
			for (int function = 0; function < 4; function++) {
				for (int group = 0; group < 4; group++) {
					String[] sprite = byFunction[function];
					for (int turn = 0; turn < GROUP_TURNS[group] + step; turn++) {
						sprite = rotateCW(sprite);
					}
					SPRITES[step][function][group] = sprite;
				}
			}
			String[] mark = NORTH_MARK;
			for (int turn = 0; turn < step; turn++) {
				mark = rotateCW(mark);
			}
			NORTH_MARKS[step] = mark;
		}

		// 直行就是左转箭头顺时针转 90°，笔画粗细天然一致
		COMPACT_SPRITES[TrafficLightPlan.Function.STRAIGHT.ordinal()] = rotateCW(BIG_LEFT);
		COMPACT_SPRITES[TrafficLightPlan.Function.LEFT.ordinal()] = BIG_LEFT;
		COMPACT_SPRITES[TrafficLightPlan.Function.RIGHT.ordinal()] = mirrorX(BIG_LEFT);
		COMPACT_SPRITES[TrafficLightPlan.Function.UTURN.ordinal()] = BIG_UTURN;
	}

	private static final int ASPHALT = 0xFF383B3F;
	private static final int ROAD_MARK = 0xFF9FA5AB;
	private static final int FRAME = 0xFFFFFFFF;
	private static final int TILE_FRAME = 0xFFB4B4B4;
	private static final int TILE_HOVER = 0x33FFFFFF;
	private static final int ARROW_COLOUR = 0xFFFFFFFF;

	// ---------------------------------------------------------------- 客户端设置（存档于 config）

	private static final Path CONFIG_PATH = FabricLoader.getInstance().getConfigDir()
			.resolve("mzyctransit-client.json");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	/** 视角模式。 */
	private enum ViewMode {
		ALWAYS_NORTH("always_north", "始终朝北"),
		FOLLOW_FACING("follow", "跟随朝向"),
		COMPACT("compact", "精简界面");

		private final String id;
		private final String label;

		ViewMode(String id, String label) {
			this.id = id;
			this.label = label;
		}

		static ViewMode byId(String id) {
			for (ViewMode mode : values()) {
				if (mode.id.equals(id)) {
					return mode;
				}
			}
			return ALWAYS_NORTH;
		}

		ViewMode next() {
			return values()[(ordinal() + 1) % values().length];
		}
	}

	/** 直行灯的两种放置样式。 */
	private enum StraightStyle {
		CIRCLE("circle", "圆圈直行"),
		ARROW("arrow", "箭头直行");

		private final String id;
		private final String label;

		StraightStyle(String id, String label) {
			this.id = id;
			this.label = label;
		}

		static StraightStyle byId(String id) {
			for (StraightStyle style : values()) {
				if (style.id.equals(id)) {
					return style;
				}
			}
			return CIRCLE;
		}

		StraightStyle next() {
			return this == CIRCLE ? ARROW : CIRCLE;
		}
	}

	private static ViewMode viewMode = ViewMode.ALWAYS_NORTH;
	private static StraightStyle straightStyle = StraightStyle.CIRCLE;
	private static Direction offset = Direction.NORTH;
	private static int compactPreset = 1;

	static {
		loadSettings();
	}

	private static void loadSettings() {
		if (!Files.exists(CONFIG_PATH)) {
			return;
		}
		try {
			JsonObject root = JsonParser.parseString(Files.readString(CONFIG_PATH, StandardCharsets.UTF_8))
					.getAsJsonObject();
			if (root.has("view_mode")) {
				viewMode = ViewMode.byId(root.get("view_mode").getAsString());
			}
			if (root.has("straight_style")) {
				straightStyle = StraightStyle.byId(root.get("straight_style").getAsString());
			}
			if (root.has("offset")) {
				offset = byName(root.get("offset").getAsString());
			}
			if (root.has("compact_preset")) {
				compactPreset = Math.min(Math.max(root.get("compact_preset").getAsInt(), 1),
						TrafficLightPlan.PRESET_COUNT);
			}
		} catch (IOException | RuntimeException exception) {
			MzycTransit.LOGGER.warn("读取全能红绿灯界面设置失败，改用默认值", exception);
		}
	}

	private static void saveSettings() {
		JsonObject root = new JsonObject();
		root.addProperty("view_mode", viewMode.id);
		root.addProperty("straight_style", straightStyle.id);
		root.addProperty("offset", offset.getName());
		root.addProperty("compact_preset", compactPreset);
		try {
			Files.createDirectories(CONFIG_PATH.getParent());
			Files.writeString(CONFIG_PATH, GSON.toJson(root), StandardCharsets.UTF_8);
		} catch (IOException exception) {
			MzycTransit.LOGGER.warn("保存全能红绿灯界面设置失败", exception);
		}
	}

	private static Direction byName(String name) {
		for (Direction direction : Direction.Plane.HORIZONTAL) {
			if (direction.getName().equals(name)) {
				return direction;
			}
		}
		return Direction.NORTH;
	}

	// ---------------------------------------------------------------- 界面状态

	private final BlockPos pos;
	private final Direction facing;
	private final List<Tile> tiles = new ArrayList<>();
	private final List<Tile> compactTiles = new ArrayList<>();
	private int gridLeft;
	private int gridTop;
	/** 整幅相位框顺时针旋转的 90° 步数。 */
	private int frameSteps;
	/** 按钮回调里改设置，重建推到下一帧开头，避免点击时改动控件列表。 */
	private boolean needsRebuild;

	public UniversalLightScreen(BlockPos pos, Direction facing) {
		super(Component.translatable("screen.mzyctransit.universal_light"));
		this.pos = pos;
		this.facing = facing;
	}

	/** 配置过程中世界继续运行，点选后能立刻看到灯亮起来。 */
	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	protected void init() {
		rebuildLayout();
	}

	private void rebuildLayout() {
		this.clearWidgets();
		this.tiles.clear();
		this.compactTiles.clear();
		this.frameSteps = rotationSteps();

		// 每个按钮的宽度按它所有可能的文本取最宽的那一个，切换时不改宽度，位置就不会挪
		int styleWidth = Math.max(56, widest("圆圈直行", "箭头直行") + 16);
		int modeWidth = Math.max(56, widest("始终朝北", "跟随朝向", "精简界面") + 16);
		int offsetWidth = Math.max(72, widest("朝向偏移：北", "朝向偏移：东", "朝向偏移：南", "朝向偏移：西") + 16);
		int styleX = this.width - 4 - styleWidth;
		int modeX = styleX - 4 - modeWidth;
		// 朝向偏移排在“箭头直行”下面，右边缘对齐
		int offsetX = styleX + styleWidth - offsetWidth;

		this.addRenderableWidget(Button.builder(Component.literal(offsetLabel()), pressed -> {
			offset = nextOffset();
			saveSettings();
			this.needsRebuild = true;
		}).bounds(offsetX, BUTTON_ROW2_Y, offsetWidth, BUTTON_HEIGHT).build());
		this.addRenderableWidget(Button.builder(Component.literal(viewMode.label), pressed -> {
			viewMode = viewMode.next();
			saveSettings();
			this.needsRebuild = true;
		}).bounds(modeX, BUTTON_ROW_Y, modeWidth, BUTTON_HEIGHT).build());
		this.addRenderableWidget(Button.builder(Component.literal(straightStyle.label), pressed -> {
			straightStyle = straightStyle.next();
			saveSettings();
			this.needsRebuild = true;
		}).bounds(styleX, BUTTON_ROW_Y, styleWidth, BUTTON_HEIGHT).build());

		if (viewMode == ViewMode.COMPACT) {
			rebuildCompact();
			return;
		}

		int gridWidth = BOX * 2 + BOX_GAP;
		int gridHeight = BOX * 2 + BOX_GAP;
		this.gridLeft = (this.width - gridWidth) / 2;
		// 贴着标题下方起排，把上面那段空白让给相位框
		this.gridTop = GRID_TOP;

		for (int preset = 1; preset <= TrafficLightPlan.PRESET_COUNT; preset++) {
			int boxX = this.gridLeft + (preset - 1) % 2 * (BOX + BOX_GAP);
			int boxY = this.gridTop + (preset - 1) / 2 * (BOX + BOX_GAP);
			int centreX = boxX + BOX / 2;
			int centreY = boxY + BOX / 2;
			for (int group = 0; group < 4; group++) {
				for (int slot = 0; slot < 4; slot++) {
					int x;
					int y;
					switch (group) {
						case 0 -> {
							// 上方组：北出向，占右侧半边四车道
							x = centreX + slot * LANE;
							y = centreY - HALF - TILE - 1;
						}
						case 1 -> {
							// 下方组：南出向，占左侧半边四车道
							x = centreX - HALF + slot * LANE;
							y = centreY + HALF + 1;
						}
						case 2 -> {
							// 左侧组：西出向，占上半边四车道
							x = centreX - HALF - TILE - 1;
							y = centreY - HALF + slot * LANE;
						}
						default -> {
							// 右侧组：东出向，占下半边四车道
							x = centreX + HALF + 1;
							y = centreY + slot * LANE;
						}
					}
					int[] rotated = rotateTile(x, y, centreX, centreY, this.frameSteps);
					this.tiles.add(new Tile(rotated[0], rotated[1], preset, group, GROUP_ORDER[group][slot]));
				}
			}
		}
	}

	private void rebuildCompact() {
		int total = COMPACT_TILE * 4 + COMPACT_GAP * 3;
		int left = (this.width - total) / 2;
		int top = (this.height - COMPACT_TILE) / 2;
		TrafficLightPlan.Function[] order = { TrafficLightPlan.Function.UTURN, TrafficLightPlan.Function.LEFT,
				TrafficLightPlan.Function.STRAIGHT, TrafficLightPlan.Function.RIGHT };
		int group = groupOf(effectiveDirection());
		for (int i = 0; i < order.length; i++) {
			this.compactTiles.add(new Tile(left + i * (COMPACT_TILE + COMPACT_GAP), top,
					compactPreset, group, order[i]));
		}

		int navNextX = this.width - 4 - NAV_WIDTH;
		int navPrevX = navNextX - 4 - NAV_WIDTH;
		int navY = this.height - 4 - NAV_HEIGHT;
		this.addRenderableWidget(Button.builder(Component.literal("<"), pressed -> {
			compactPreset = compactPreset <= 1 ? TrafficLightPlan.PRESET_COUNT : compactPreset - 1;
			saveSettings();
			this.needsRebuild = true;
		}).bounds(navPrevX, navY, NAV_WIDTH, NAV_HEIGHT).build());
		this.addRenderableWidget(Button.builder(Component.literal(">"), pressed -> {
			compactPreset = compactPreset >= TrafficLightPlan.PRESET_COUNT ? 1 : compactPreset + 1;
			saveSettings();
			this.needsRebuild = true;
		}).bounds(navNextX, navY, NAV_WIDTH, NAV_HEIGHT).build());
	}

	@Override
	public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		if (this.needsRebuild) {
			this.needsRebuild = false;
			rebuildLayout();
		}
		super.render(graphics, mouseX, mouseY, partialTick);
		graphics.drawCenteredString(this.font, this.title, this.width / 2, 6, 0xFFFFFFFF);

		Tile hovered;
		if (viewMode == ViewMode.COMPACT) {
			hovered = renderCompact(graphics, mouseX, mouseY);
		} else {
			hovered = renderGrid(graphics, mouseX, mouseY);
		}

		String facingText = "当前朝向：" + chinese(presentedFacing());
		graphics.drawString(this.font, facingText, this.width - 4 - this.font.width(facingText), 4,
				0xFFFFFFFF, true);

		if (hovered != null) {
			Block block = MzycTransit.planLight(hovered.preset(), hovered.function(),
					GROUP_AXIS[hovered.group()], arrowStyle(hovered.function()));
			if (block != null) {
				graphics.renderTooltip(this.font, block.getName(), mouseX, mouseY);
			}
		}
	}

	/** 四相位总览：路口底图 + 四个方位组 + 每个框的指北针。 */
	private Tile renderGrid(GuiGraphics graphics, int mouseX, int mouseY) {
		for (int preset = 1; preset <= TrafficLightPlan.PRESET_COUNT; preset++) {
			int boxX = this.gridLeft + (preset - 1) % 2 * (BOX + BOX_GAP);
			int boxY = this.gridTop + (preset - 1) / 2 * (BOX + BOX_GAP);
			drawRoad(graphics, boxX, boxY);
			outline(graphics, boxX, boxY, BOX, BOX, FRAME);
			graphics.drawString(this.font, "相位" + preset, boxX + 4, boxY + 3, 0xFFFFFFFF, true);
			drawSprite(graphics, NORTH_MARKS[this.frameSteps], boxX + BOX - 11, boxY + 4, 1, ARROW_COLOUR);
		}

		Tile hovered = null;
		for (Tile tile : this.tiles) {
			outline(graphics, tile.x(), tile.y(), TILE, TILE, TILE_FRAME);
			boolean hover = tile.contains(mouseX, mouseY, TILE);
			if (hover) {
				graphics.fill(tile.x(), tile.y(), tile.x() + TILE, tile.y() + TILE, TILE_HOVER);
				hovered = tile;
			}
			String[] sprite = tileSprite(tile);
			drawSprite(graphics, sprite, tile.x() + (TILE - sprite[0].length()) / 2,
					tile.y() + (TILE - sprite.length) / 2, 1, ARROW_COLOUR);
		}
		return hovered;
	}

	/** 精简界面：相位号 + 当前出向的四个功能，右下角翻相位。 */
	private Tile renderCompact(GuiGraphics graphics, int mouseX, int mouseY) {
		Tile hovered = null;
		int top = this.compactTiles.isEmpty() ? this.height / 2 : this.compactTiles.get(0).y();
		graphics.drawCenteredString(this.font, "相位" + compactPreset, this.width / 2, top - 16, 0xFFFFFFFF);

		for (Tile tile : this.compactTiles) {
			outline(graphics, tile.x(), tile.y(), COMPACT_TILE, COMPACT_TILE, TILE_FRAME);
			boolean hover = tile.contains(mouseX, mouseY, COMPACT_TILE);
			if (hover) {
				graphics.fill(tile.x() + 1, tile.y() + 1,
						tile.x() + COMPACT_TILE - 1, tile.y() + COMPACT_TILE - 1, TILE_HOVER);
				hovered = tile;
			}
			String[] sprite = tileSprite(tile);
			drawSprite(graphics, sprite,
					tile.x() + (COMPACT_TILE - sprite[0].length()) / 2,
					tile.y() + (COMPACT_TILE - sprite.length) / 2,
					1, ARROW_COLOUR);
		}
		return hovered;
	}

	private int widest(String... labels) {
		int max = 0;
		for (String label : labels) {
			max = Math.max(max, this.font.width(label));
		}
		return max;
	}

	/** 指示按钮上的文字：朝向偏移按方位读。 */
	private String offsetLabel() {
		return "朝向偏移：" + chinese(offset);
	}

	private String chinese(Direction direction) {
		return switch (direction) {
			case NORTH -> "北";
			case SOUTH -> "南";
			case WEST -> "西";
			default -> "东";
		};
	}

	/** 灯面所朝的方向：方块的面朝北时灯面实际朝南，界面上按灯面读。 */
	private Direction presentedFacing() {
		return this.facing.getOpposite();
	}

	/** 只有直行才区分圆圈版与箭头版。 */
	private boolean arrowStyle(TrafficLightPlan.Function function) {
		return function == TrafficLightPlan.Function.STRAIGHT && straightStyle == StraightStyle.ARROW;
	}

	/** 直行在圆圈模式下换成空心圆环，其余一律用像素箭头。 */
	private String[] tileSprite(Tile tile) {
		boolean straight = tile.function() == TrafficLightPlan.Function.STRAIGHT;
		if (viewMode == ViewMode.COMPACT) {
			if (straight && straightStyle == StraightStyle.CIRCLE) {
				return RING_COMPACT;
			}
			return COMPACT_SPRITES[tile.function().ordinal()];
		}
		if (straight && straightStyle == StraightStyle.CIRCLE) {
			return RING_TILE;
		}
		return SPRITES[this.frameSteps][tile.function().ordinal()][tile.group()];
	}

	/** 整幅相位框顺时针旋转的步数：跟随朝向时按灯面朝向转，另外随时叠加朝向偏移。 */
	private int rotationSteps() {
		int steps = steps(offset);
		if (viewMode == ViewMode.FOLLOW_FACING) {
			steps += steps(presentedFacing());
		}
		return steps % 4;
	}

	/** 顺时针旋转步数：北 0、西 1、南 2、东 3，正好把该方位转到顶端。 */
	private static int steps(Direction direction) {
		return switch (direction) {
			case NORTH -> 0;
			case WEST -> 1;
			case SOUTH -> 2;
			default -> 3;
		};
	}

	/** 灯面朝向叠加朝向偏移之后真正代表的那条出向。 */
	private Direction effectiveDirection() {
		int base = switch (presentedFacing()) {
			case NORTH -> 0;
			case EAST -> 1;
			case SOUTH -> 2;
			default -> 3;
		};
		int shift = switch (offset) {
			case NORTH -> 0;
			case EAST -> 1;
			case SOUTH -> 2;
			default -> 3;
		};
		return switch ((base + shift) % 4) {
			case 0 -> Direction.NORTH;
			case 1 -> Direction.EAST;
			case 2 -> Direction.SOUTH;
			default -> Direction.WEST;
		};
	}

	/** 出向 → 方位组。 */
	private static int groupOf(Direction direction) {
		return switch (direction) {
			case NORTH -> 0;
			case SOUTH -> 1;
			case WEST -> 2;
			default -> 3;
		};
	}

	/** 把选项方块绕相位框中心顺时针旋转若干步，位置仍是整像素。 */
	private static int[] rotateTile(int x, int y, int centreX, int centreY, int steps) {
		// 格子宽度是奇数，半格是 .5，直接在整数坐标里转会差一像素；
		// 把坐标一律放大两倍再转，转完再折半，四次旋转严丝合缝。
		int tileX2 = 2 * x + TILE;
		int tileY2 = 2 * y + TILE;
		int centreX2 = 2 * centreX;
		int centreY2 = 2 * centreY;
		for (int step = 0; step < steps; step++) {
			int nextX2 = centreX2 - (tileY2 - centreY2);
			int nextY2 = centreY2 + (tileX2 - centreX2);
			tileX2 = nextX2;
			tileY2 = nextY2;
		}
		return new int[] { (tileX2 - TILE) / 2, (tileY2 - TILE) / 2 };
	}

	/**
	 * 简化路口：双向八车道。
	 *
	 * <p>路面铺成十字，四个角是空地。车道线一律实线，只画在路口之外的四段路面上，
	 * 正中路口那块（四面按钮围起来的方格）留空不画线，四角当然也没有线。</p>
	 */
	private void drawRoad(GuiGraphics graphics, int boxX, int boxY) {
		int centreX = boxX + BOX / 2;
		int centreY = boxY + BOX / 2;
		graphics.fill(boxX, centreY - HALF, boxX + BOX, centreY + HALF, ASPHALT);
		graphics.fill(centreX - HALF, boxY, centreX + HALF, boxY + BOX, ASPHALT);

		int westEnd = centreX - HALF;
		int eastStart = centreX + HALF;
		int northEnd = centreY - HALF;
		int southStart = centreY + HALF;

		for (int line = 1; line < 8; line++) {
			int offset = -HALF + line * LANE;
			if (line == 4) {
				continue;
			}
			// 横向车道线：西段与东段
			graphics.fill(boxX, centreY + offset, westEnd, centreY + offset + 1, ROAD_MARK);
			graphics.fill(eastStart, centreY + offset, boxX + BOX, centreY + offset + 1, ROAD_MARK);
			// 纵向车道线：北段与南段
			graphics.fill(centreX + offset, boxY, centreX + offset + 1, northEnd, ROAD_MARK);
			graphics.fill(centreX + offset, southStart, centreX + offset + 1, boxY + BOX, ROAD_MARK);
		}

		// 正中双实线，同样只画在路口之外的四段：横的两条在西段与东段，竖的两条在北段与南段
		graphics.fill(centreX - 3, boxY, centreX - 2, northEnd, ROAD_MARK);
		graphics.fill(centreX - 3, southStart, centreX - 2, boxY + BOX, ROAD_MARK);
		graphics.fill(centreX + 1, boxY, centreX + 2, northEnd, ROAD_MARK);
		graphics.fill(centreX + 1, southStart, centreX + 2, boxY + BOX, ROAD_MARK);
		graphics.fill(boxX, centreY - 3, westEnd, centreY - 2, ROAD_MARK);
		graphics.fill(eastStart, centreY - 3, boxX + BOX, centreY - 2, ROAD_MARK);
		graphics.fill(boxX, centreY + 1, westEnd, centreY + 2, ROAD_MARK);
		graphics.fill(eastStart, centreY + 1, boxX + BOX, centreY + 2, ROAD_MARK);
	}

	private void drawSprite(GuiGraphics graphics, String[] sprite, int originX, int originY, int scale,
			int colour) {
		int height = sprite.length;
		int width = sprite[0].length();
		for (int row = 0; row < height; row++) {
			String pixels = sprite[row];
			for (int column = 0; column < width; column++) {
				if (pixels.charAt(column) == '#') {
					graphics.fill(originX + column * scale, originY + row * scale,
							originX + (column + 1) * scale, originY + (row + 1) * scale, colour);
				}
			}
		}
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (button == 0) {
			List<Tile> candidates = viewMode == ViewMode.COMPACT ? this.compactTiles : this.tiles;
			int size = viewMode == ViewMode.COMPACT ? COMPACT_TILE : TILE;
			for (Tile tile : candidates) {
				if (tile.contains(mouseX, mouseY, size)) {
					sendSelection(tile);
					onClose();
					return true;
				}
			}
		}
		return super.mouseClicked(mouseX, mouseY, button);
	}

	/** 方位按顺时针循环：北 → 东 → 南 → 西。 */
	private static Direction nextOffset() {
		return switch (offset) {
			case NORTH -> Direction.EAST;
			case EAST -> Direction.SOUTH;
			case SOUTH -> Direction.WEST;
			default -> Direction.NORTH;
		};
	}

	private void sendSelection(Tile tile) {
		FriendlyByteBuf buf = PacketByteBufs.create();
		buf.writeBlockPos(this.pos);
		buf.writeVarInt(tile.preset());
		buf.writeVarInt(tile.function().ordinal());
		buf.writeVarInt(GROUP_AXIS[tile.group()].ordinal());
		buf.writeBoolean(arrowStyle(tile.function()));
		ClientPlayNetworking.send(MzycTransit.REPLACE_LIGHT_CHANNEL, buf);
	}

	/** 空心圆环像素图：按到圆心的距离筛出等比半径区间内的格子。 */
	private static String[] ring(int size, double outer, double inner) {
		double centre = (size - 1) / 2.0D;
		String[] sprite = new String[size];
		for (int row = 0; row < size; row++) {
			StringBuilder line = new StringBuilder(size);
			for (int column = 0; column < size; column++) {
				double dx = column - centre;
				double dy = row - centre;
				double distance = Math.sqrt(dx * dx + dy * dy);
				line.append(distance <= outer && distance >= inner ? '#' : '.');
			}
			sprite[row] = line.toString();
		}
		return sprite;
	}

	private static void outline(GuiGraphics graphics, int x, int y, int width, int height, int colour) {
		graphics.fill(x, y, x + width, y + 1, colour);
		graphics.fill(x, y + height - 1, x + width, y + height, colour);
		graphics.fill(x, y, x + 1, y + height, colour);
		graphics.fill(x + width - 1, y, x + width, y + height, colour);
	}

	private static String[] mirrorX(String[] sprite) {
		String[] mirrored = new String[sprite.length];
		for (int row = 0; row < sprite.length; row++) {
			mirrored[row] = new StringBuilder(sprite[row]).reverse().toString();
		}
		return mirrored;
	}

	private static String[] rotateCW(String[] sprite) {
		int height = sprite.length;
		int width = sprite[0].length();
		String[] rotated = new String[width];
		for (int column = 0; column < width; column++) {
			StringBuilder row = new StringBuilder(height);
			for (int line = height - 1; line >= 0; line--) {
				row.append(sprite[line].charAt(column));
			}
			rotated[column] = row.toString();
		}
		return rotated;
	}

	private record Tile(int x, int y, int preset, int group, TrafficLightPlan.Function function) {
		boolean contains(double mouseX, double mouseY, int size) {
			return mouseX >= this.x && mouseX < this.x + size && mouseY >= this.y && mouseY < this.y + size;
		}
	}
}
