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
import net.minecraft.client.gui.components.EditBox;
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
 * 全能红绿灯的配置界面：精简版，中间列出当前出向的四个功能选项，右下角“&lt;”“&gt;”翻相位。
 *
 * <p><b>朝向</b>按灯面读：方块的面朝北时灯面实际朝南，界面据此显示南。</p>
 *
 * <p><b>偏移</b>把灯面朝向整体转 90° 重新解读（北出向被当成东出向，南北互换、东西互换），
 * 关闭时按灯面原样读。开关状态与直行样式存进 {@code config/mzyctransit-client.json}，
 * 退出重进游戏后保持；首次安装（没有配置文件）默认关闭。</p>
 *
 * <p>点选某个选项即通过 {@link MzycTransit#REPLACE_LIGHT_CHANNEL} 请求服务端把这座全能红绿灯
 * 换成对应动态灯，朝向沿用这座方块的朝向，随后界面关闭，聊天栏不做任何输出。</p>
 */
public class UniversalLightScreen extends Screen {
	/** 精简界面：四个大一些的选项排成一行，图标按 1:1 像素绘制。 */
	private static final int COMPACT_TILE = 26;
	private static final int COMPACT_GAP = 14;
	/** 常亮灯页三行格子之间的间隔。 */
	private static final int STATIC_GAP = 10;
	private static final int NAV_WIDTH = 20;
	private static final int NAV_HEIGHT = 18;
	private static final int BUTTON_HEIGHT = 18;
	private static final int BUTTON_ROW_Y = 14;
	/** 第二行按钮（偏移开关），排在“圆圈直行”下面，大小与之一致。 */
	private static final int BUTTON_ROW2_Y = 36;

	/** 左上角的「偏移时间（秒）」输入框：尺寸与屏蔽界面 / 刷子界面完全一致。 */
	private static final int FIELD_WIDTH = 140;
	private static final int FIELD_HEIGHT = 20;
	private static final int FIELD_MARGIN = 6;
	/** 输入框上沿：让开标题那一行（标题在 y=6、8 像素高）。 */
	private static final int FIELD_TOP = 18;
	/** 说明文字画在输入框右侧，与框留 6 px。 */
	private static final int FIELD_LABEL_GAP = 6;
	private static final Component OFFSET_LABEL = Component.literal("偏移时间（秒）");
	/** 标签颜色：跟界面里的说明文字同一档灰。 */
	private static final int LABEL_COLOUR = 0xFFD0D0D0;

	/** 每个方位组对应的行车轴：0 北、1 南、2 西、3 东。 */
	private static final TrafficLightPlan.Axis[] GROUP_AXIS = {
			TrafficLightPlan.Axis.NS, TrafficLightPlan.Axis.NS,
			TrafficLightPlan.Axis.EW, TrafficLightPlan.Axis.EW };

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

	/** 精简界面的大圆环，对应圆圈灯镜。 */
	private static final String[] RING_COMPACT = ring(21, 9.5, 7.6);

	/** 电车直行图标：一条居中的竖条，与灯面上的白色竖条同一形状。 */
	private static final String[] TRAM_BAR = bar(21, 4, 17, 9, 12);

	/** 画一条居中的实心竖条。 */
	private static String[] bar(int size, int fromRow, int toRow, int fromColumn, int toColumn) {
		String[] sprite = new String[size];
		for (int row = 0; row < size; row++) {
			StringBuilder line = new StringBuilder(size);
			for (int column = 0; column < size; column++) {
				boolean filled = row >= fromRow && row < toRow
						&& column >= fromColumn && column < toColumn;
				line.append(filled ? '#' : '.');
			}
			sprite[row] = line.toString();
		}
		return sprite;
	}

	/** [功能] → 精简界面的图标。 */
	private static final String[][] COMPACT_SPRITES = new String[4][];

	static {
		// 直行就是左转箭头顺时针转 90°，笔画粗细天然一致
		COMPACT_SPRITES[TrafficLightPlan.Function.STRAIGHT.ordinal()] = rotateCW(BIG_LEFT);
		COMPACT_SPRITES[TrafficLightPlan.Function.LEFT.ordinal()] = BIG_LEFT;
		COMPACT_SPRITES[TrafficLightPlan.Function.RIGHT.ordinal()] = mirrorX(BIG_LEFT);
		COMPACT_SPRITES[TrafficLightPlan.Function.UTURN.ordinal()] = BIG_UTURN;
	}

	private static final int TILE_FRAME = 0xFFB4B4B4;
	private static final int TILE_HOVER = 0x33FFFFFF;
	private static final int ARROW_COLOUR = 0xFFFFFFFF;
	/** 常亮灯页三行的图标颜色：上红、中黄、下绿。 */
	private static final int[] STATIC_ROW_COLOURS = { 0xFFFF5A5A, 0xFFFFC21E, 0xFF35D04A };

	// ---------------------------------------------------------------- 客户端设置（存档于 config）

	private static final Path CONFIG_PATH = FabricLoader.getInstance().getConfigDir()
			.resolve("mzyctransit-client.json");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	/** 直行灯三种样式的按钮文字。 */
	private static String straightLabel(TrafficLightPlan.StraightStyle style) {
		return switch (style) {
			case CIRCLE -> "圆圈直行";
			case ARROW -> "箭头直行";
			case TRAM -> "电车直行";
		};
	}

	/** 直行样式按 圆圈 → 箭头 → 电车 → 圆圈 轮换。 */
	private static TrafficLightPlan.StraightStyle nextStraightStyle(TrafficLightPlan.StraightStyle style) {
		return STRAIGHT_STYLES[(style.ordinal() + 1) % STRAIGHT_STYLES.length];
	}

	/** 直行灯的三种放置样式：圆圈灯镜 / 直行箭头 / 电车竖条。 */
	private static final TrafficLightPlan.StraightStyle[] STRAIGHT_STYLES = TrafficLightPlan.StraightStyle.values();

	/** 偏移开关：关闭（默认）按灯面原样读，开启后南北出向互换为东西。 */
	private static boolean offsetEnabled;
	private static TrafficLightPlan.StraightStyle straightStyle = TrafficLightPlan.StraightStyle.CIRCLE;
	private static int compactPreset = 1;
	/** 初始时间偏移（秒）：和当前页号一样按客户端记忆，新建灯时自动带上。 */
	private static int offsetSeconds;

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
			if (root.has("offset_enabled")) {
				offsetEnabled = root.get("offset_enabled").getAsBoolean();
			} else if (root.has("offset")) {
				// 兼容旧配置：以前存的是偏移方位，非北即视为开启
				offsetEnabled = !root.get("offset").getAsString().equals("north");
			}
			if (root.has("straight_style")) {
				straightStyle = TrafficLightPlan.StraightStyle.byId(root.get("straight_style").getAsString());
			}
			if (root.has("compact_preset")) {
				compactPreset = Math.min(Math.max(root.get("compact_preset").getAsInt(), 1),
						MzycTransit.PAGE_STATIC);
			}
			if (root.has("offset_seconds")) {
				offsetSeconds = clampOffset(root.get("offset_seconds").getAsInt());
			}
		} catch (IOException | RuntimeException exception) {
			MzycTransit.LOGGER.warn("读取全能红绿灯界面设置失败，改用默认值", exception);
		}
	}

	private static void saveSettings() {
		JsonObject root = new JsonObject();
		root.addProperty("offset_enabled", offsetEnabled);
		root.addProperty("straight_style", straightStyle.id());
		root.addProperty("compact_preset", compactPreset);
		root.addProperty("offset_seconds", offsetSeconds);
		try {
			Files.createDirectories(CONFIG_PATH.getParent());
			Files.writeString(CONFIG_PATH, GSON.toJson(root), StandardCharsets.UTF_8);
		} catch (IOException exception) {
			MzycTransit.LOGGER.warn("保存全能红绿灯界面设置失败", exception);
		}
	}

	// ---------------------------------------------------------------- 界面状态

	private final BlockPos pos;
	private final Direction facing;
	/** 打开界面的那个全能方块：只影响悬停提示里显示的方块名，选项与行为完全一致 */
	private final Block origin;
	private final List<Tile> compactTiles = new ArrayList<>();
	/** 左上角的偏移输入框：只在相位 1..5 页存在。 */
	private EditBox offsetField;
	/** 按钮回调里改设置，重建推到下一帧开头，避免点击时改动控件列表。 */
	private boolean needsRebuild;

	public UniversalLightScreen(BlockPos pos, Direction facing, Block origin) {
		super(Component.translatable("screen.mzyctransit.universal_light"));
		this.pos = pos;
		this.facing = facing;
		this.origin = origin;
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
		this.compactTiles.clear();
		this.offsetField = null;

		// 左上角的「偏移时间（秒）」：每一页都在、每一页都能输入（相位 6 / 常亮页填了不生效，
		// 服务端按页号决定收不收）。说明文字画在框右侧（见 render），框内无占位字、悬停不弹提示。
		{
			EditBox field = new EditBox(this.font, FIELD_MARGIN, FIELD_TOP, FIELD_WIDTH, FIELD_HEIGHT,
					OFFSET_LABEL);
			field.setMaxLength(3);
			field.setFilter(text -> text.matches("\\d*"));
			field.setValue(Integer.toString(offsetSeconds));
			field.setResponder(text -> offsetSeconds = text.isEmpty() ? 0 : clampOffset(Integer.parseInt(text)));
			this.offsetField = field;
			this.addRenderableWidget(field);
			// 输入框刚建出来就拿到焦点，点开界面直接能敲数字（不用先点一下框）
			this.setInitialFocus(field);
		}

		// 每个按钮的宽度按它所有可能的文本取最宽的那一个，切换时不改宽度，位置就不会挪
		int styleWidth = Math.max(56,
				widest("圆圈直行", "箭头直行", "电车直行", "偏移开启", "偏移关闭") + 16);
		int styleX = this.width - 4 - styleWidth;

		this.addRenderableWidget(Button.builder(Component.literal(offsetLabel()), pressed -> {
			offsetEnabled = !offsetEnabled;
			saveSettings();
			this.needsRebuild = true;
		}).bounds(styleX, BUTTON_ROW2_Y, styleWidth, BUTTON_HEIGHT).build());
		// 人行红绿灯也保留这一栏：能点、能切换文字，但它的“直行”按钮恒为圆圈，切换不改变任何东西
		this.addRenderableWidget(Button.builder(Component.literal(straightLabel(straightStyle)), pressed -> {
			straightStyle = nextStraightStyle(straightStyle);
			saveSettings();
			this.needsRebuild = true;
		}).bounds(styleX, BUTTON_ROW_Y, styleWidth, BUTTON_HEIGHT).build());

		rebuildCompact();
	}

	private void rebuildCompact() {
		int total = COMPACT_TILE * 4 + COMPACT_GAP * 3;
		int left = (this.width - total) / 2;
		int top = (this.height - COMPACT_TILE) / 2;
		TrafficLightPlan.Function[] order = { TrafficLightPlan.Function.UTURN, TrafficLightPlan.Function.LEFT,
				TrafficLightPlan.Function.STRAIGHT, TrafficLightPlan.Function.RIGHT };
		int group = groupOf(effectiveDirection());
		if (compactPreset == MzycTransit.PAGE_STATIC) {
			// 第 7 页：常亮灯，列顺序与相位 1..5 一致（掉头 / 左转 / 直行 / 右转），
			// 行是颜色：普通灯上红 / 中黄 / 下绿，行人灯只有上红 / 下绿
			buildStaticGrid(group, order);
		} else if (pedestrianMode()) {
			// 人行红绿灯只有直行一个选项（相位 6 的按钮虽然照旧是圆圈，但仍按相位 6 发请求）
			this.compactTiles.add(new Tile((this.width - COMPACT_TILE) / 2, top,
					compactPreset, group, TrafficLightPlan.Function.STRAIGHT, -1, COMPACT_TILE));
		} else {
			for (int i = 0; i < order.length; i++) {
				this.compactTiles.add(new Tile(left + i * (COMPACT_TILE + COMPACT_GAP), top,
						compactPreset, group, order[i], -1, COMPACT_TILE));
			}
		}

		final int lastPage = lastPage();
		int navNextX = this.width - 4 - NAV_WIDTH;
		int navPrevX = navNextX - 4 - NAV_WIDTH;
		int navY = this.height - 4 - NAV_HEIGHT;
		this.addRenderableWidget(Button.builder(Component.literal("<"), pressed -> {
			compactPreset = compactPreset <= 1 ? lastPage : compactPreset - 1;
			saveSettings();
			this.needsRebuild = true;
		}).bounds(navPrevX, navY, NAV_WIDTH, NAV_HEIGHT).build());
		this.addRenderableWidget(Button.builder(Component.literal(">"), pressed -> {
			compactPreset = compactPreset >= lastPage ? 1 : compactPreset + 1;
			saveSettings();
			this.needsRebuild = true;
		}).bounds(navNextX, navY, NAV_WIDTH, NAV_HEIGHT).build());
	}

	/** 常亮灯页：与相位页同样的四列（掉头 / 左转 / 直行 / 右转），行是颜色。 */
	private void buildStaticGrid(int group, TrafficLightPlan.Function[] order) {
		// 行人灯只有直行，也没有黄灯：一列、上红下绿，格子大小与其它页一致
		boolean pedestrian = pedestrianMode();
		TrafficLightPlan.Function[] functions = pedestrian
				? new TrafficLightPlan.Function[] { TrafficLightPlan.Function.STRAIGHT }
				: order;
		int[] colors = pedestrian ? new int[] { 0, 2 } : new int[] { 0, 1, 2 };
		int tile = COMPACT_TILE;
		int gap = STATIC_GAP;
		int totalWidth = tile * functions.length + gap * (functions.length - 1);
		int totalHeight = tile * colors.length + gap * (colors.length - 1);
		int left = (this.width - totalWidth) / 2;
		int top = (this.height - totalHeight) / 2;
		for (int row = 0; row < colors.length; row++) {
			for (int column = 0; column < functions.length; column++) {
				this.compactTiles.add(new Tile(left + column * (tile + gap),
						top + row * (tile + gap), compactPreset, group, functions[column], colors[row], tile));
			}
		}
	}

	/** 可翻的最后一页：相位 1..5、相位 6（按钮触发）、第 7 页常亮灯。 */
	private int lastPage() {
		return MzycTransit.PAGE_STATIC;
	}

	/** 只有相位 1..5 的灯吃“初始时间偏移”：相位 6 由按钮触发，常亮灯不走时钟。 */
	private boolean hasOffsetField() {
		return compactPreset >= 1 && compactPreset <= TrafficLightPlan.PRESET_COUNT;
	}

	private static int clampOffset(int seconds) {
		return Math.max(0, Math.min(
				com.mzycab.mzyctransit.block.entity.TrafficLightDisplayBlockEntity.MAX_OFFSET_SECONDS, seconds));
	}

	@Override
	public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		this.renderBackground(graphics);
		if (this.needsRebuild) {
			this.needsRebuild = false;
			rebuildLayout();
		}
		super.render(graphics, mouseX, mouseY, partialTick);
		graphics.drawCenteredString(this.font, this.title, this.width / 2, 6, 0xFFFFFFFF);

		// 偏移输入框右侧的说明文字（框内不带占位字，悬停也不弹提示）
		if (this.offsetField != null) {
			int labelX = this.offsetField.getX() + FIELD_WIDTH + FIELD_LABEL_GAP;
			int labelY = this.offsetField.getY() + (FIELD_HEIGHT - 8) / 2;
			graphics.drawString(this.font, OFFSET_LABEL, labelX, labelY, LABEL_COLOUR, false);
		}

		Tile hovered = renderCompact(graphics, mouseX, mouseY);

		String facingText = "朝向：" + chinese(presentedFacing()) + "/偏移：" + chinese(effectiveDirection());
		graphics.drawString(this.font, facingText, this.width - 4 - this.font.width(facingText), 4,
				0xFFFFFFFF, true);

		if (hovered != null) {
			Block block = previewLight(hovered);
			if (block != null) {
				graphics.renderTooltip(this.font, block.getName(), mouseX, mouseY);
			}
		}
	}

	/** 悬停提示用：按原方块的外型家族取将被替换成的那个灯。 */
	private Block previewLight(Tile tile) {
		if (tile.isStatic()) {
			if (origin == MzycTransit.TRAFFIC_LIGHT_R2) {
				// 行人灯只有红人 / 绿人：色号 0 = 红、2 = 绿
				return MzycTransit.r2StaticLight(tile.color() == 0 ? 0 : 1);
			}
			int variant = MzycTransit.staticVariant(tile.function(), styleOf(tile.function()));
			if (origin == MzycTransit.TRAFFIC_LIGHT_H10) {
				return MzycTransit.h10StaticLight(variant, tile.color());
			}
			if (origin == MzycTransit.TRAFFIC_LIGHT_C5) {
				return MzycTransit.c5StaticLight(variant, tile.color());
			}
			return MzycTransit.staticLight(variant, tile.color());
		}
		TrafficLightPlan.Function function = tile.function();
		TrafficLightPlan.Axis axis = GROUP_AXIS[tile.group()];
		TrafficLightPlan.StraightStyle style = styleOf(function);
		if (tile.preset() == MzycTransit.PAGE_BUTTON) {
			if (origin == MzycTransit.TRAFFIC_LIGHT_R2) {
				return MzycTransit.r2Phase6Light(axis);
			}
			int family = origin == MzycTransit.TRAFFIC_LIGHT_H10 ? 2
					: origin == MzycTransit.TRAFFIC_LIGHT_C5 ? 1 : 0;
			return MzycTransit.phase6Light(function, axis, style, family);
		}
		if (origin == MzycTransit.TRAFFIC_LIGHT_R2) {
			return MzycTransit.r2PlanLight(tile.preset(), axis);
		}
		if (origin == MzycTransit.TRAFFIC_LIGHT_C5) {
			return MzycTransit.yellowPlanLight(tile.preset(), function, axis, style);
		}
		if (origin == MzycTransit.TRAFFIC_LIGHT_H10) {
			return MzycTransit.h10PlanLight(tile.preset(), function, axis, style);
		}
		return MzycTransit.planLight(tile.preset(), function, axis, style);
	}

	/** 精简界面：页号 + 当前出向的选项，右下角翻页。 */
	private Tile renderCompact(GuiGraphics graphics, int mouseX, int mouseY) {
		Tile hovered = null;
		int top = this.compactTiles.isEmpty() ? this.height / 2 : this.compactTiles.get(0).y();
		graphics.drawCenteredString(this.font, pageLabel(), this.width / 2, top - 16, 0xFFFFFFFF);

		for (Tile tile : this.compactTiles) {
			outline(graphics, tile.x(), tile.y(), tile.size(), tile.size(), TILE_FRAME);
			boolean hover = tile.contains(mouseX, mouseY);
			if (hover) {
				graphics.fill(tile.x() + 1, tile.y() + 1,
						tile.x() + tile.size() - 1, tile.y() + tile.size() - 1, TILE_HOVER);
				hovered = tile;
			}
			String[] sprite = tileSprite(tile);
			drawSprite(graphics, sprite,
					tile.x() + (tile.size() - sprite[0].length()) / 2,
					tile.y() + (tile.size() - sprite.length) / 2,
					1, tile.isStatic() ? STATIC_ROW_COLOURS[tile.color()] : ARROW_COLOUR);
		}
		return hovered;
	}

	/** 页标题：1..5 是动态相位，6 是按钮触发相位，7 是常亮灯页。 */
	private String pageLabel() {
		return "相位" + compactPreset;
	}

	private int widest(String... labels) {
		int max = 0;
		for (String label : labels) {
			max = Math.max(max, this.font.width(label));
		}
		return max;
	}

	/** 指示偏移按钮上的文字。 */
	private String offsetLabel() {
		return offsetEnabled ? "偏移开启" : "偏移关闭";
	}

	private String chinese(Direction direction) {
		return switch (direction) {
			case NORTH -> "北";
			case SOUTH -> "南";
			case WEST -> "西";
			default -> "东";
		};
	}

	/** 打开界面的是不是人行红绿灯：只有直行一个选项，也没有样式栏。 */
	private boolean pedestrianMode() {
		return this.origin == MzycTransit.TRAFFIC_LIGHT_R2;
	}

	/** 灯面所朝的方向：方块的面朝北时灯面实际朝南，界面上按灯面读。 */
	private Direction presentedFacing() {
		return this.facing.getOpposite();
	}

	/** 只有直行区分样式；其余功能一律按圆圈处理（与方块的实际 overlayKind 一致）。 */
	private TrafficLightPlan.StraightStyle styleOf(TrafficLightPlan.Function function) {
		if (pedestrianMode()) {
			// 人行灯只有圆圈人形灯格，样式选择不参与
			return TrafficLightPlan.StraightStyle.CIRCLE;
		}
		return function == TrafficLightPlan.Function.STRAIGHT ? straightStyle
				: TrafficLightPlan.StraightStyle.CIRCLE;
	}

	/** 直行按当前样式画圆环 / 箭头 / 竖条，其余功能用各自的像素箭头。 */
	private String[] tileSprite(Tile tile) {
		if (pedestrianMode()) {
			// 人行灯一律画圆圈（相位页和常亮灯页都是）：人形图案 25 行，26 像素的格子里留不出
			// 余量，按 1:1 不缩放就只能顶到边框；红 / 绿靠格子的颜色区分
			return RING_COMPACT;
		}
		if (tile.function() == TrafficLightPlan.Function.STRAIGHT) {
			// 第 7 页的“直行”与相位页一致：图标跟着右上角的样式按钮走
			return switch (straightStyle) {
				case CIRCLE -> RING_COMPACT;
				case ARROW -> COMPACT_SPRITES[TrafficLightPlan.Function.STRAIGHT.ordinal()];
				case TRAM -> TRAM_BAR;
			};
		}
		return COMPACT_SPRITES[tile.function().ordinal()];
	}

	/** 灯面朝向真正代表的那条出向：偏移关闭按原样读，开启后整体顺时针转 90°（南北互换为东西）。 */
	private Direction effectiveDirection() {
		int base = switch (presentedFacing()) {
			case NORTH -> 0;
			case EAST -> 1;
			case SOUTH -> 2;
			default -> 3;
		};
		return switch ((base + (offsetEnabled ? 1 : 0)) % 4) {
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
			for (Tile tile : this.compactTiles) {
				if (tile.contains(mouseX, mouseY)) {
					sendSelection(tile);
					onClose();
					return true;
				}
			}
		}
		return super.mouseClicked(mouseX, mouseY, button);
	}

	private void sendSelection(Tile tile) {
		TrafficLightPlan.StraightStyle style = styleOf(tile.function());
		// 常亮灯页才用得上：灯型（直行跟着样式按钮走）与颜色，其它页一律 -1
		int variant = tile.isStatic() ? MzycTransit.staticVariant(tile.function(), style) : -1;
		FriendlyByteBuf buf = PacketByteBufs.create();
		buf.writeBlockPos(this.pos);
		buf.writeVarInt(tile.preset());
		buf.writeVarInt(tile.function().ordinal());
		buf.writeVarInt(GROUP_AXIS[tile.group()].ordinal());
		buf.writeVarInt(style.ordinal());
		buf.writeVarInt(variant);
		buf.writeVarInt(tile.color());
		// 新建出来的灯直接带上“初始时间偏移”：相位 1..5 才吃，其余页服务端会忽略
		buf.writeVarInt(hasOffsetField() ? clampOffset(offsetSeconds) : 0);
		ClientPlayNetworking.send(MzycTransit.REPLACE_LIGHT_CHANNEL, buf);
	}

	/** 关界面时把偏移秒数记进客户端设置（和“当前页”一样跨启动保留）。 */
	@Override
	public void onClose() {
		saveSettings();
		super.onClose();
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

	private record Tile(int x, int y, int preset, int group, TrafficLightPlan.Function function, int color,
			int size) {
		/** 这一格是不是常亮灯（第 7 页）：是的话 color 有值。 */
		boolean isStatic() {
			return this.color >= 0;
		}

		boolean contains(double mouseX, double mouseY) {
			return mouseX >= this.x && mouseX < this.x + this.size
					&& mouseY >= this.y && mouseY < this.y + this.size;
		}
	}
}
