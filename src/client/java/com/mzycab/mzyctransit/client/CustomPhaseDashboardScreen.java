package com.mzycab.mzyctransit.client;

import com.mzycab.mzyctransit.block.Display;
import com.mzycab.mzyctransit.block.GreenFlash;
import com.mzycab.mzyctransit.block.TrafficLightC3Block;
import com.mzycab.mzyctransit.block.TrafficLightPlan;
import com.mzycab.mzyctransit.block.TrafficLightPlanBlock;
import com.mzycab.mzyctransit.block.TrafficLightR2PlanBlock;
import com.mzycab.mzyctransit.traffic.CustomPhaseJunction;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 自定义相位板界面。
 *
 * <p>左侧 144 像素深色栏（顶部一排 上一页 / 页码 / 下一页 / 搜索框，中间 20 像素一行的列表，
 * 悬浮显示图标，底部是按钮与名字/秒数/颜色），右侧是黑底的地形俯视图，上面叠路口范围、
 * 相位 5 灯位像素、玩家标记与鼠标坐标。</p>
 *
 * <p>整套界面按原版 {@link Screen} 自绘：尺寸、颜色、位置与 1.21.1 版逐项一致，
 * 不再引用 MTR 仪表板的任何控件；没装 MTR 时只是不画车站站台那一层。</p>
 */
public class CustomPhaseDashboardScreen extends Screen {
	private static final int PANEL = 144;
	private static final int LIST_Y = 20;
	/** 列表内容起点：MTR 的 24 像素表头（翻页按钮 + 搜索框）。 */
	private static final int LIST_TOP = LIST_Y + 24;
	private static final int ROW_HEIGHT = 20;
	private static final int HEADER_Y = LIST_Y + 2;

	private static final int ARGB_PANEL = 0xFF121212;
	private static final int ARGB_WHITE = 0xFFFFFFFF;
	/** 相位编辑里的四态：绿 / 红 / 关 / 黄闪。 */
	private static final int ARGB_GREEN = 0xFF35D04A;
	private static final int ARGB_RED = 0xFFE23A3A;
	private static final int ARGB_AMBER = 0xFFFFC21E;
	private static final int ARGB_GRAY = 0xFFBFBFBF;
	private static final int DEFAULT_COLOR = 0x808080;

	private static final int POPUP_WIDTH = 62;
	private static final int POPUP_ROW = 18;
	private static final int POPUP_ROWS = 4;
	/**
	 * 灯态菜单的默认顺序：绿 / 红 / 闪 / 关。
	 *
	 * <p>如果这盏灯在当前相位里本来就是绿，说明玩家多半是来把它改掉的，
	 * 于是把「红」提到第一项（红 / 绿 / 闪 / 关），少点一格。</p>
	 */
	private static final int[] POPUP_ORDER_DEFAULT = {
			CustomPhaseJunction.LIGHT_GREEN, CustomPhaseJunction.LIGHT_RED,
			CustomPhaseJunction.LIGHT_FLASH, CustomPhaseJunction.LIGHT_OFF };
	private static final int[] POPUP_ORDER_RED_FIRST = {
			CustomPhaseJunction.LIGHT_RED, CustomPhaseJunction.LIGHT_GREEN,
			CustomPhaseJunction.LIGHT_FLASH, CustomPhaseJunction.LIGHT_OFF };

	private static final int SCAN_HALF = 128;
	private static final int NEARBY_HALF = 48;

	private static final double SCALE_LOWER_LIMIT = 0.0078125D;
	private static final double SCALE_UPPER_LIMIT = 64.0D;

	/**
	 * 地图上画路口名字的最低门槛（屏幕像素）：路口地框在屏幕上最长的那一边不足这么多像素就不画名字。
	 *
	 * <p>口径照 MTR 的地图（{@code WidgetMap.canDrawAreaText}：{@code scale >= 80 / max(宽, 深)}），
	 * 缩得太小的时候名字会挤成一团，索性只留色块。想更早 / 更晚显示名字就改这一个数。</p>
	 */
	private static final double MAP_LABEL_MIN_PIXELS = 80.0D;

	private static final boolean MTR_LOADED = FabricLoader.getInstance().isModLoaded("mtr");
	/**
	 * MTR 4.x 才有的核心包（{@code org.mtr.core.*}）。1.20.1 上还可能装 MTR 3.2.2，
	 * 那一版没有这个包，站台/车站数据无从取起，直接不画、不排序，免得开面板时抛
	 * {@code NoClassDefFoundError}。
	 */
	private static final boolean MTR4_LOADED = MTR_LOADED && hasClass("org.mtr.core.data.Data");

	private static boolean hasClass(String name) {
		try {
			Class.forName(name, false, CustomPhaseDashboardScreen.class.getClassLoader());
			return true;
		} catch (Throwable ignored) {
			return false;
		}
	}

	private static final ResourceLocation ICON_FOCUS = icon("icon_focus");
	private static final ResourceLocation ICON_FOCUS_HOVERED = icon("icon_focus_highlighted");
	private static final ResourceLocation ICON_UP = icon("icon_up");
	private static final ResourceLocation ICON_UP_HOVERED = icon("icon_up_highlighted");
	private static final ResourceLocation ICON_DOWN = icon("icon_down");
	private static final ResourceLocation ICON_DOWN_HOVERED = icon("icon_down_highlighted");
	private static final ResourceLocation ICON_DRAW_AREA = icon("icon_draw_area");
	private static final ResourceLocation ICON_DRAW_AREA_HOVERED = icon("icon_draw_area_highlighted");
	private static final ResourceLocation ICON_EDIT = icon("icon_edit");
	private static final ResourceLocation ICON_EDIT_HOVERED = icon("icon_edit_highlighted");
	private static final ResourceLocation ICON_DELETE = icon("icon_delete");
	private static final ResourceLocation ICON_DELETE_HOVERED = icon("icon_delete_highlighted");
	private static final ResourceLocation ICON_LEFT = icon("icon_left");
	private static final ResourceLocation ICON_LEFT_HOVERED = icon("icon_left_highlighted");
	private static final ResourceLocation ICON_RIGHT = icon("icon_right");
	private static final ResourceLocation ICON_RIGHT_HOVERED = icon("icon_right_highlighted");

	private enum Mode {
		/** 一级：路口列表 */
		JUNCTIONS,
		/** 二级：相位列表 */
		PHASES,
		/** 一级：正在地图上划路口范围 */
		DRAW_JUNCTION,
		/** 二级：新建相位 */
		CREATE_PHASE,
		/** 二级：编辑相位 */
		EDIT_PHASE,
		/** 一级：避让区间列表（所有路口的避让区间都列在这里） */
		AVOID_ZONES,
		/** 一级：正在地图上划避让区间 */
		DRAW_AVOID,
		/** 一级：编辑避让区间的名字 / 颜色 */
		EDIT_AVOID
	}

	private record LightMark(int x, int y, int z, Direction facing, TrafficLightPlan.Function function,
			TrafficLightC3Block block, boolean pedestrian) {
	}

	/**
	 * 列表里的一行。
	 *
	 * @param junctionId 路口行 = 自己的 id；相位行 / 避让行 = 0（避让区间独立，不挂路口）
	 * @param phaseIndex 相位行 = 相位下标；避让行 = 避让区间下标；路口行 = -1
	 */
	private record Entry(long junctionId, int phaseIndex, String label, int color, boolean junction, boolean avoid) {
	}

	private final BlockPos boardPos;
	private Mode mode = Mode.JUNCTIONS;

	private final MapTerrain terrain = new MapTerrain();
	/** 顶部两个页签：「相位」（原「路口」）与「避让」。 */
	private Button tabPhases;
	private Button tabAvoid;
	private Button buttonAdd;
	private Button buttonDone;
	private Button buttonCancel;
	private Button buttonZoomIn;
	private Button buttonZoomOut;
	private Button buttonPrev;
	private Button buttonNext;
	private Button buttonColor;
	private EditBox nameField;
	private EditBox secondsField;
	private EditBox searchField;

	private String search = "";
	private CustomPhaseJunction draft;
	private boolean draftExisting;
	private CustomPhaseJunction selected;
	private CustomPhaseJunction.Phase phaseDraft;
	/** 正在新建 / 编辑的避让区间草稿。 */
	private CustomPhaseJunction.AvoidZone avoidDraft;
	/** 草稿对应的避让区间下标（-1 = 新建）。 */
	private int avoidIndex = -1;
	/** 当前弹出菜单的行顺序（见 {@link #POPUP_ORDER_DEFAULT}）。 */
	private int[] popupOrder = POPUP_ORDER_DEFAULT;
	private int phaseIndex = -1;
	private int color = DEFAULT_COLOR;
	private boolean hasRect;
	private boolean draggingRect;
	private int dragStartX;
	private int dragStartZ;
	private int dragEndX;
	private int dragEndZ;
	/** 编辑避让区间前它原来的框：在图上只是点了一下（没拖动）就恢复它，别把框缩成 1 格。 */
	private int avoidEditFromX;
	private int avoidEditFromZ;
	private int avoidEditToX;
	private int avoidEditToZ;

	private boolean pressInMap;
	private boolean pressDragged;
	private boolean panning;
	private double pressX;
	private double pressY;
	private LightMark pressLight;

	private boolean popupVisible;
	private double popupX;
	private double popupY;
	private LightMark popupLight;
	private int popupRows = POPUP_ROWS;

	private double scale = 1.0D;
	private double centerX;
	private double centerZ;

	private final Map<Long, LightMark> lights = new LinkedHashMap<>();
	private final Map<Long, LightMark> allLights = new LinkedHashMap<>();
	private long allLightsSignature = Long.MIN_VALUE;
	private int lightsChunkX = Integer.MIN_VALUE;
	private int lightsChunkZ = Integer.MIN_VALUE;
	/** 灯色缓存：同一 tick 内每盏灯只算一次颜色（渲染帧率远高于 20 tick/s）。 */
	private final Map<Long, Integer> liveColorCache = new HashMap<>();
	private long liveColorCacheTick = Long.MIN_VALUE;
	private int liveColorCacheLightCount = -1;

	private final List<Entry> entries = new ArrayList<>();
	private long listSignature = Long.MIN_VALUE;
	private String listSignatureMode = "";
	/** MTR 站台表的指纹（站台数 / 线路数 / 每条线的站数），变了就重排列表；没装 MTR 时恒为 0。 */
	private long platformSignature = Long.MIN_VALUE;
	private int page;
	private int totalPages = 1;
	private int hoverRow = -1;
	private int seenRevision = -1;

	public CustomPhaseDashboardScreen(BlockPos boardPos) {
		super(Component.literal("自定义相位"));
		this.boardPos = boardPos;
		// 每次打开都从「相位」页开始
		this.mode = Mode.JUNCTIONS;
		final LocalPlayer player = Minecraft.getInstance().player;
		if (player != null) {
			this.centerX = player.getX();
			this.centerZ = player.getZ();
		}
	}

	private static ResourceLocation icon(String name) {
		return new ResourceLocation("mzyctransit", "textures/gui/" + name + ".png");
	}

	// ---------------------------------------------------------------- 控件

	@Override
	protected void init() {
		final int height = this.height;
		final int bottomRow = height - 20;

		// 照 MTR 仪表板的页签排法：面板宽三等分、按钮高 SQUARE_SIZE、彼此不留缝，右边空出来
		this.tabPhases = this.addRenderableWidget(Button.builder(Component.literal("相位"),
				button -> this.switchTab(Mode.JUNCTIONS)).bounds(0, 0, PANEL / 3, 20).build());
		this.tabAvoid = this.addRenderableWidget(Button.builder(Component.literal("避让"),
				button -> this.switchTab(Mode.AVOID_ZONES)).bounds(PANEL / 3, 0, PANEL / 3, 20).build());
		this.buttonAdd = this.addRenderableWidget(Button.builder(Component.literal("新建路口"),
				button -> this.onAdd()).bounds(0, bottomRow, PANEL, 20).build());
		this.buttonDone = this.addRenderableWidget(Button.builder(Component.literal("完成"),
				button -> this.onDone()).bounds(0, bottomRow, PANEL, 20).build());
		this.buttonCancel = this.addRenderableWidget(Button.builder(Component.literal("取消"),
				button -> this.onCancel()).bounds(0, bottomRow - 22, PANEL, 20).build());
		this.buttonZoomIn = this.addRenderableWidget(Button.builder(Component.literal("+"),
				button -> this.zoom(1.0D, PANEL + this.mapWidth() / 2.0D, height / 2.0D))
				.bounds(this.width - 40, bottomRow - 20, 20, 20).build());
		this.buttonZoomOut = this.addRenderableWidget(Button.builder(Component.literal("-"),
				button -> this.zoom(-1.0D, PANEL + this.mapWidth() / 2.0D, height / 2.0D))
				.bounds(this.width - 20, bottomRow - 20, 20, 20).build());
		this.buttonPrev = this.addRenderableWidget(Button.builder(Component.empty(),
				button -> this.setPage(this.page - 1)).bounds(0, HEADER_Y, 20, 20).build());
		this.buttonNext = this.addRenderableWidget(Button.builder(Component.empty(),
				button -> this.setPage(this.page + 1)).bounds(60, HEADER_Y, 20, 20).build());
		this.buttonColor = this.addRenderableWidget(Button.builder(Component.empty(), button -> this.openColor())
				.bounds(50, height - 42, 44, 20).build());

		this.nameField = this.addRenderableWidget(new EditBox(this.font, 2, height - 64, 140, 20,
				Component.literal("名字")));
		this.nameField.setMaxLength(24);
		this.nameField.setHint(Component.literal("名字"));
		this.nameField.setResponder(text -> {
			if (this.phaseDraft != null) {
				this.phaseDraft.setName(text);
			} else if (this.draft != null) {
				this.draft.setName(text);
			} else if (this.avoidDraft != null) {
				this.avoidDraft.setName(text);
			}
		});

		this.secondsField = this.addRenderableWidget(new EditBox(this.font, 2, height - 42, 44, 20,
				Component.literal("秒")));
		this.secondsField.setMaxLength(4);
		this.secondsField.setHint(Component.literal("秒"));
		this.secondsField.setFilter(text -> text.matches("\\d*"));
		this.secondsField.setResponder(text -> {
			if (this.phaseDraft != null && !text.isEmpty()) {
				try {
					this.phaseDraft.setSeconds(Integer.parseInt(text));
				} catch (NumberFormatException ignored) {
				}
			}
		});

		this.searchField = this.addRenderableWidget(new EditBox(this.font, PANEL - 62, HEADER_Y,
				PANEL - 84, 20, Component.literal("")));
		this.searchField.setMaxLength(256);
		this.searchField.setHint(Component.literal("搜索"));
		this.searchField.setResponder(text -> {
			if (!this.search.equals(text)) {
				this.search = text;
				this.listSignature = Long.MIN_VALUE;
				this.refreshList();
			}
		});
		this.searchField.setValue(this.search);

		// 重开界面（含取色界面返回、窗口缩放）时按当前草稿把输入框填回去
		if (this.phaseDraft != null) {
			this.nameField.setValue(this.phaseDraft.name());
			this.secondsField.setValue(Integer.toString(this.phaseDraft.seconds()));
		} else if (this.draft != null) {
			this.nameField.setValue(this.draft.name());
		} else if (this.avoidDraft != null) {
			this.nameField.setValue(this.avoidDraft.name());
		}

		this.listSignature = Long.MIN_VALUE;
		this.layout();
	}

	/** 只改控件位置与显隐，不重建控件，避免在按钮回调里改列表。 */
	private void layout() {
		final int height = this.height;
		final boolean phaseFields = isPhaseEditing();
		final boolean junctionFields = this.mode == Mode.DRAW_JUNCTION;
		final boolean avoidFields = this.mode == Mode.DRAW_AVOID || this.mode == Mode.EDIT_AVOID;
		final boolean fields = phaseFields || junctionFields || avoidFields;
		final boolean listMode = this.mode == Mode.JUNCTIONS || this.mode == Mode.PHASES
				|| this.mode == Mode.AVOID_ZONES;

		this.tabPhases.active = this.mode != Mode.JUNCTIONS;
		this.tabAvoid.active = this.mode != Mode.AVOID_ZONES;
		this.buttonAdd.visible = listMode;
		this.buttonAdd.setMessage(Component.literal(switch (this.mode) {
			case PHASES -> "新建相位";
			case AVOID_ZONES -> "新建避让区间";
			default -> "新建路口";
		}));
		// 避让根栏没有「完成」：避让区间独立于路口，不需要借它退回相位页
		this.buttonDone.visible = this.mode == Mode.PHASES || fields;
		this.buttonDone.setMessage(Component.literal(phaseFields ? "保存相位" : "完成"));
		// 照 MTR：范围还没划出来（或划成 0 格）时 done 是灰的，不能点
		this.buttonDone.active = !(junctionFields || this.mode == Mode.DRAW_AVOID) || this.hasRect;
		this.buttonCancel.visible = junctionFields || avoidFields;
		this.nameField.visible = fields;
		this.secondsField.visible = phaseFields;
		this.buttonColor.visible = fields;

		setBounds(this.tabPhases, 0, 0, PANEL / 3, 20);
		setBounds(this.tabAvoid, PANEL / 3, 0, PANEL / 3, 20);
		if (this.mode == Mode.PHASES) {
			// 相位根栏下面还有「完成」，新建按钮让一行（和「取消」同一水平位置）
			setBounds(this.buttonAdd, 0, height - 42, PANEL, 20);
		} else {
			// 路口 / 避让根栏：下面没有别的按钮，直接贴到面板最底，不留空行
			setBounds(this.buttonAdd, 0, height - 20, PANEL, 20);
		}
		setBounds(this.buttonDone, 0, height - 20, PANEL, 20);
		setBounds(this.buttonCancel, 0, height - 42, PANEL, 20);
		setBounds(this.buttonZoomIn, this.width - 40, height - 40, 20, 20);
		setBounds(this.buttonZoomOut, this.width - 20, height - 40, 20, 20);
		setBounds(this.nameField, 2, height - 64, 140, 20);
		setBounds(this.secondsField, 2, height - 42, 44, 20);
		setBounds(this.buttonColor, 50, height - 42, 44, 20);
		setBounds(this.buttonPrev, 0, HEADER_Y, 20, 20);
		setBounds(this.buttonNext, 60, HEADER_Y, 20, 20);
		setBounds(this.searchField, PANEL - 62, HEADER_Y, PANEL - 84, 20);

		if (phaseFields) {
			// 名字与秒数同一行：秒数贴在名字右侧，名字缩短让位；颜色在下一行
			setBounds(this.nameField, 2, height - 64, 92, 20);
			setBounds(this.secondsField, 96, height - 64, 44, 20);
			setBounds(this.buttonColor, 2, height - 42, 44, 20);
		} else if (junctionFields || avoidFields) {
			setBounds(this.nameField, 2, height - 64, 92, 20);
			setBounds(this.buttonColor, 98, height - 64, 44, 20);
		}

		this.refreshList();
	}

	private static void setBounds(net.minecraft.client.gui.components.AbstractWidget widget, int x, int y, int width,
			int height) {
		widget.setX(x);
		widget.setY(y);
		widget.setWidth(width);
	}

	/** 列表可视高度：和 1.20.4 一样，底部留 92 / 80 / 56 像素。 */
	private int listHeight() {
		final boolean fields = isPhaseEditing() || this.mode == Mode.DRAW_JUNCTION
				|| this.mode == Mode.DRAW_AVOID || this.mode == Mode.EDIT_AVOID;
		if (fields) {
			return this.height - 92;
		}
		return this.mode == Mode.PHASES || this.mode == Mode.AVOID_ZONES ? this.height - 80 : this.height - 56;
	}

	private int itemsToShow() {
		return Math.max(1, (this.listHeight() - 24) / ROW_HEIGHT);
	}

	// ---------------------------------------------------------------- 渲染

	@Override
	public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
		this.renderMap(guiGraphics, mouseX, mouseY);
		guiGraphics.fill(0, 0, PANEL, this.height, ARGB_PANEL);
		this.drawOverlayTexts(guiGraphics);
		if (this.popupVisible && isPhaseEditing()) {
			this.drawPopup(guiGraphics);
		}
		this.drawList(guiGraphics, mouseX, mouseY);
		super.render(guiGraphics, mouseX, mouseY, partialTick);
		this.drawPageArrows(guiGraphics, mouseX, mouseY);
		this.drawColorBlock(guiGraphics);
	}

	/** 右侧地图：黑底 + 区块地形 + MTR 车站站台 + 路口 / 灯位 / 玩家 + 鼠标坐标。 */
	private void renderMap(GuiGraphics guiGraphics, int mouseX, int mouseY) {
		final int mapWidth = this.mapWidth();
		guiGraphics.fill(PANEL, 0, this.width, this.height, 0xFF000000);
		guiGraphics.enableScissor(PANEL, 0, this.width, this.height);
		this.terrain.draw(guiGraphics, this.scale, this.centerX, this.centerZ, PANEL, 0, mapWidth, this.height);
		final Level level = Minecraft.getInstance().level;
		if (MTR4_LOADED && level != null) {
			MtrMapOverlay.draw(guiGraphics, this.font, level, this.scale, this.centerX, this.centerZ, PANEL, 0,
					mapWidth, this.height);
		}
		this.drawPlayerSymbol(guiGraphics);
		final boolean phaseEditing = isPhaseEditing();
		final List<CustomPhaseJunction> junctions = CustomPhaseClientData.junctions();
		for (CustomPhaseJunction junction : junctions) {
			drawMapRect(guiGraphics, junction.minX(), junction.minZ(), junction.maxX() + 1, junction.maxZ() + 1,
					0x40000000 | junction.color());
			drawMapOutline(guiGraphics, junction.minX(), junction.minZ(), junction.maxX() + 1, junction.maxZ() + 1,
					0xFF000000 | junction.color());
		}
		if (this.selected != null) {
			drawMapOutline(guiGraphics, this.selected.minX(), this.selected.minZ(), this.selected.maxX() + 1,
					this.selected.maxZ() + 1, ARGB_WHITE);
		}
		final boolean avoidMode = this.mode == Mode.AVOID_ZONES || this.mode == Mode.DRAW_AVOID
				|| this.mode == Mode.EDIT_AVOID;
		if (avoidMode) {
			// 避让页：所有避让区间（独立对象，不分路口）按自己的颜色画出来
			for (CustomPhaseJunction.AvoidZone zone : CustomPhaseClientData.zones()) {
				drawMapRect(guiGraphics, zone.minX(), zone.minZ(), zone.maxX() + 1, zone.maxZ() + 1,
						0x50000000 | zone.color());
				drawMapOutline(guiGraphics, zone.minX(), zone.minZ(), zone.maxX() + 1, zone.maxZ() + 1,
						0xFF000000 | zone.color());
			}
		}
		if (this.hasRect && this.draft != null) {
			drawMapRect(guiGraphics, this.draft.minX(), this.draft.minZ(), this.draft.maxX() + 1,
					this.draft.maxZ() + 1, 0x55FFFFFF);
			drawMapOutline(guiGraphics, this.draft.minX(), this.draft.minZ(), this.draft.maxX() + 1,
					this.draft.maxZ() + 1, ARGB_WHITE);
		}
		if (this.hasRect && this.avoidDraft != null) {
			drawMapRect(guiGraphics, this.avoidDraft.minX(), this.avoidDraft.minZ(), this.avoidDraft.maxX() + 1,
					this.avoidDraft.maxZ() + 1, 0x66FFFFFF);
			drawMapOutline(guiGraphics, this.avoidDraft.minX(), this.avoidDraft.minZ(), this.avoidDraft.maxX() + 1,
					this.avoidDraft.maxZ() + 1, ARGB_WHITE);
		}
		if (phaseEditing) {
			// 相位页：路口内的灯按本相位四态上色，路口外的灯照实时灯色作参照（都不能改）
			ensureAllLights();
			for (LightMark light : this.allLights.values()) {
				final long key = CustomPhaseJunction.columnKey(light.x(), light.z());
				final boolean controllable = this.lights.containsKey(key);
				final boolean hovered = controllable && !this.popupVisible && this.lightContains(light, mouseX, mouseY);
				final int markerColor = controllable && this.phaseDraft != null
						? phaseColor(this.phaseDraft.stateOf(key), light.pedestrian()) : liveLightColor(light);
				drawLightMarker(guiGraphics, light, markerColor, hovered);
			}
		} else {
			// 一级界面：所有相位 5 灯头都按真实灯色实时变化（绿/红/黄闪/灰）
			ensureAllLights();
			for (LightMark light : this.allLights.values()) {
				drawLightMarker(guiGraphics, light, liveLightColor(light), false);
			}
		}
		guiGraphics.disableScissor();

		for (CustomPhaseJunction junction : junctions) {
			// 缩得太小时不画名字（MTR 地图同一口径）：地框在屏幕上最长的一边不足 80 像素就只留色块
			if (this.scale * Math.max(junction.maxX() - junction.minX(),
					junction.maxZ() - junction.minZ()) < MAP_LABEL_MIN_PIXELS) {
				continue;
			}
			final int screenX = (int) this.projectX(junction.minX());
			final int screenY = (int) this.projectY(junction.minZ());
			if (screenX > PANEL && screenX < this.width - 8 && screenY > 2 && screenY < this.height - 12) {
				guiGraphics.drawString(this.font, junction.name(), screenX + 2, screenY + 2, ARGB_WHITE, true);
			}
		}

		if (avoidMode) {
			// 避让区间的名字：口径与路口名完全一致（缩得太小不画、画在框左上角内侧）
			for (CustomPhaseJunction.AvoidZone zone : CustomPhaseClientData.zones()) {
				if (this.scale * Math.max(zone.maxX() - zone.minX(),
						zone.maxZ() - zone.minZ()) < MAP_LABEL_MIN_PIXELS) {
					continue;
				}
				final int screenX = (int) this.projectX(zone.minX());
				final int screenY = (int) this.projectY(zone.minZ());
				if (screenX > PANEL && screenX < this.width - 8 && screenY > 2 && screenY < this.height - 12) {
					guiGraphics.drawString(this.font, zone.name(), screenX + 2, screenY + 2, ARGB_WHITE, true);
				}
			}
		}

		final LocalPlayer player = Minecraft.getInstance().player;
		if (player != null) {
			// 光标所在的世界坐标（保留一位小数）：直接按投影反算，别用取整后的 worldX/worldZ
			final double cursorX = (mouseX - PANEL - this.mapWidth() / 2.0D) / this.scale + this.centerX;
			final double cursorZ = (mouseY - this.height / 2.0D) / this.scale + this.centerZ;
			final String text = String.format(Locale.ROOT, "(%.1f, %.1f)", cursorX, cursorZ);
			guiGraphics.drawString(this.font, text, this.width - 6 - this.font.width(text), 6, ARGB_WHITE, false);
		}
	}

	private void drawPlayerSymbol(GuiGraphics guiGraphics) {
		final LocalPlayer player = Minecraft.getInstance().player;
		if (player == null) {
			return;
		}
		final double x = this.projectX(player.getX());
		final double y = this.projectY(player.getZ());
		if (x < PANEL - 4 || x > this.width + 4 || y < -4 || y > this.height + 4) {
			return;
		}
		fill(guiGraphics, Math.max(PANEL, x - 2), y - 3, Math.min(this.width, x + 2), y + 3, ARGB_WHITE);
		fill(guiGraphics, Math.max(PANEL, x - 3), y - 2, Math.min(this.width, x + 3), y + 2, ARGB_WHITE);
		fill(guiGraphics, Math.max(PANEL, x - 2), y - 2, Math.min(this.width, x + 2), y + 2, 0xFF42A5F4);
	}

	private void drawOverlayTexts(GuiGraphics guiGraphics) {
		final boolean phaseEditing = isPhaseEditing();
		if (!phaseEditing) {
			guiGraphics.drawString(this.font, "灯位 " + this.allLights.size(), this.width - 62, 4, 0xFFBBBBBB, true);
		}
		if (this.mode == Mode.DRAW_JUNCTION && this.hasRect && this.draft != null) {
			guiGraphics.drawString(this.font,
					this.draft.name() + " " + this.draft.width() + "×" + this.draft.depth(), PANEL + 6,
					this.height - 32, ARGB_WHITE, true);
		}
		if (phaseEditing && this.lights.isEmpty()) {
			guiGraphics.drawString(this.font, "本路口范围内没有找到相位 5 的灯头（车道灯或人行灯）", PANEL + 6,
					this.height - 48, 0xFFFF8080, true);
		}
		if (this.avoidDraft != null && this.hasRect) {
			guiGraphics.drawString(this.font, this.avoidDraft.name() + " "
					+ (this.avoidDraft.maxX() - this.avoidDraft.minX() + 1) + "×"
					+ (this.avoidDraft.maxZ() - this.avoidDraft.minZ() + 1), PANEL + 6, this.height - 32,
					ARGB_WHITE, true);
		}
	}

	private void drawColorBlock(GuiGraphics guiGraphics) {
		if (!this.buttonColor.visible) {
			return;
		}
		final int x = this.buttonColor.getX();
		final int y = this.buttonColor.getY();
		// 和 MTR 的颜色选择器一样：整块按钮涂成当前颜色，外扩 1 像素盖住按钮边
		guiGraphics.fill(x - 1, y - 1, x + this.buttonColor.getWidth() + 1,
				y + this.buttonColor.getHeight() + 1, 0xFF000000 | (this.color & 0xFFFFFF));
	}

	// ---------------------------------------------------------------- 列表

	private void drawList(GuiGraphics guiGraphics, int mouseX, int mouseY) {
		final int x = 0;
		final int y = LIST_Y;
		final int width = PANEL;
		guiGraphics.drawCenteredString(this.font, (this.page + 1) + "/" + this.totalPages, x + 40, y + 8,
				ARGB_WHITE);

		this.hoverRow = this.hoverRowAt(mouseX, mouseY);
		final int items = this.itemsToShow();
		for (int i = 0; i < items; i++) {
			final int index = i + items * this.page;
			if (index >= this.entries.size()) {
				break;
			}
			final Entry entry = this.entries.get(index);
			final int drawY = ROW_HEIGHT * i + 6 + 24;
			final int top = y + drawY;
			guiGraphics.fill(x + 6, top, x + 14, top + 8, 0xFF000000 | entry.color());
			final String text = entry.label();
			final int textWidth = this.font.width(text);
			final int available = width - 20;
			guiGraphics.pose().pushPose();
			guiGraphics.pose().translate(x + 20, 0.0F, 0.0F);
			if (textWidth > available) {
				guiGraphics.pose().scale((float) available / (float) textWidth, 1.0F, 1.0F);
			}
			guiGraphics.drawString(this.font, text, 0, top, ARGB_WHITE, false);
			guiGraphics.pose().popPose();
		}

		if (this.hoverRow >= 0) {
			this.drawRowIcons(guiGraphics, y + this.hoverRow * ROW_HEIGHT + 24, mouseX,
					this.entries.get(this.hoverRow));
		}
	}

	/**
	 * 行内图标：照 MTR 仪表板的排法从右往左逐个摆 —— 删除 124，然后依次往左每 20 像素一个。
	 *
	 * <p>路口行：删除 124、编辑 104、重划范围 84、聚焦 64。
	 * 相位行：删除 124、上移 104、下移 84、编辑 64（与 MTR 线路站台列表的顺序一致）。
	 * 避让行：删除 124、编辑 104、聚焦 84（三个紧挨到底，中间不留空）。</p>
	 *
	 * <p>路口行只有「聚焦」一个视角按钮：点一下就居中并把缩放拉到刚好装下这个路口，
	 * 原来是「定位」和「聚焦」两个，合并成一个，样式用中心方块实心的那款。</p>
	 *
	 * <p>1.20.4 里路口行「重划范围 / 编辑」两个图标的回调是对调的，这里保持原样，
	 * 免得用起来和旧版不一样。</p>
	 */
	private void drawRowIcons(GuiGraphics guiGraphics, int top, int mouseX, Entry entry) {
		final int rowTop = top;
		if (entry.junction()) {
			drawIcon(guiGraphics, ICON_FOCUS, ICON_FOCUS_HOVERED, 64, rowTop, mouseX);
			drawIcon(guiGraphics, ICON_DRAW_AREA, ICON_DRAW_AREA_HOVERED, 84, rowTop, mouseX);
			drawIcon(guiGraphics, ICON_EDIT, ICON_EDIT_HOVERED, 104, rowTop, mouseX);
		} else if (entry.avoid()) {
			// 避让行三个按钮紧贴右侧、中间不留空：聚焦 84、编辑 104、删除 124（124~144 到底）
			drawIcon(guiGraphics, ICON_FOCUS, ICON_FOCUS_HOVERED, 84, rowTop, mouseX);
			drawIcon(guiGraphics, ICON_EDIT, ICON_EDIT_HOVERED, 104, rowTop, mouseX);
		} else {
			drawIcon(guiGraphics, ICON_EDIT, ICON_EDIT_HOVERED, 64, rowTop, mouseX);
			if (this.canReorderPhases()) {
				drawIcon(guiGraphics, ICON_DOWN, ICON_DOWN_HOVERED, 84, rowTop, mouseX);
				drawIcon(guiGraphics, ICON_UP, ICON_UP_HOVERED, 104, rowTop, mouseX);
			}
		}
		drawIcon(guiGraphics, ICON_DELETE, ICON_DELETE_HOVERED, 124, rowTop, mouseX);
	}

	/**
	 * 相位能不能上/下移：搜索中不行（过滤后下标会错位，MTR 也是这么处理的），
	 * 只有一条相位不行，正在编辑某条相位时也不行（草稿里的下标会被挪乱）。
	 */
	private boolean canReorderPhases() {
		if (this.phaseDraft != null || !this.search.isEmpty() || this.selected == null) {
			return false;
		}
		return this.selected.phases().size() > 1;
	}

	private void drawIcon(GuiGraphics guiGraphics, ResourceLocation normal, ResourceLocation hovered, int x, int y,
			int mouseX) {
		final boolean over = mouseX >= x && mouseX < x + 20;
		guiGraphics.blit(over ? hovered : normal, x, y, 20, 20, 0.0F, 0.0F, 40, 40, 40, 40);
	}

	private void drawPageArrows(GuiGraphics guiGraphics, int mouseX, int mouseY) {
		final boolean hoverPrev = this.buttonPrev.active && mouseX >= this.buttonPrev.getX()
				&& mouseX < this.buttonPrev.getX() + 20 && mouseY >= this.buttonPrev.getY()
				&& mouseY < this.buttonPrev.getY() + 20;
		final boolean hoverNext = this.buttonNext.active && mouseX >= this.buttonNext.getX()
				&& mouseX < this.buttonNext.getX() + 20 && mouseY >= this.buttonNext.getY()
				&& mouseY < this.buttonNext.getY() + 20;
		guiGraphics.blit(hoverPrev ? ICON_LEFT_HOVERED : ICON_LEFT, this.buttonPrev.getX(), this.buttonPrev.getY(),
				20, 20, 0.0F, 0.0F, 40, 40, 40, 40);
		guiGraphics.blit(hoverNext ? ICON_RIGHT_HOVERED : ICON_RIGHT, this.buttonNext.getX(), this.buttonNext.getY(),
				20, 20, 0.0F, 0.0F, 40, 40, 40, 40);
	}

	private int hoverRowAt(double mouseX, double mouseY) {
		if (mouseX < 0 || mouseX >= PANEL || mouseY < LIST_TOP
				|| mouseY >= LIST_Y + 24 + ROW_HEIGHT * this.itemsToShow()) {
			return -1;
		}
		final int index = (int) ((mouseY - LIST_TOP) / ROW_HEIGHT);
		return index + this.itemsToShow() * this.page < this.entries.size() ? index : -1;
	}

	private boolean handleListClick(double mouseX, double mouseY) {
		final int row = this.hoverRowAt(mouseX, mouseY);
		if (row < 0) {
			return false;
		}
		final Entry entry = this.entries.get(row + this.itemsToShow() * this.page);
		final boolean junction = entry.junction();
		if (mouseX >= 124) {
			this.onDelete(entry);
			return true;
		}
		if (junction) {
			if (mouseX >= 64 && mouseX < 84) {
				this.onFocus(entry);
			} else if (mouseX >= 84 && mouseX < 104) {
				// 与 1.20.4 一致：这个位置是「重划范围」的图标，但回调走的是编辑
				this.onEdit(entry);
			} else if (mouseX >= 104 && mouseX < 124) {
				this.onDrawArea(entry);
			} else {
				return false;
			}
		} else if (entry.avoid()) {
			if (mouseX >= 84 && mouseX < 104) {
				this.onFocus(entry);
			} else if (mouseX >= 104 && mouseX < 124) {
				this.onEdit(entry);
			} else {
				return false;
			}
		} else if (mouseX >= 64 && mouseX < 84) {
			this.onEdit(entry);
		} else if (mouseX >= 84 && mouseX < 104) {
			if (!this.canReorderPhases()) {
				return false;
			}
			this.onMovePhase(entry, 1);
		} else if (mouseX >= 104 && mouseX < 124) {
			if (!this.canReorderPhases()) {
				return false;
			}
			this.onMovePhase(entry, -1);
		} else {
			return false;
		}
		return true;
	}

	private void setPage(int newPage) {
		this.page = Math.max(0, Math.min(this.totalPages - 1, newPage));
		this.buttonPrev.active = this.page > 0;
		this.buttonNext.active = this.page < this.totalPages - 1;
	}

	private long listSignature() {
		long hash = 1469598103934665603L;
		hash = (hash ^ this.mode.ordinal()) * 1099511628211L;
		hash = (hash ^ this.search.hashCode()) * 1099511628211L;
		if (this.mode == Mode.JUNCTIONS || this.mode == Mode.DRAW_JUNCTION) {
			for (CustomPhaseJunction junction : CustomPhaseClientData.junctions()) {
				hash = (hash ^ junction.id()) * 1099511628211L;
				hash = (hash ^ junction.name().hashCode()) * 1099511628211L;
				hash = (hash ^ junction.color()) * 1099511628211L;
			}
		} else if (this.mode == Mode.AVOID_ZONES || this.mode == Mode.DRAW_AVOID
				|| this.mode == Mode.EDIT_AVOID) {
			for (CustomPhaseJunction.AvoidZone zone : CustomPhaseClientData.zones()) {
				hash = (hash ^ zone.id()) * 1099511628211L;
				hash = (hash ^ zone.name().hashCode()) * 1099511628211L;
				hash = (hash ^ zone.color()) * 1099511628211L;
				hash = (hash ^ zone.minX()) * 1099511628211L;
				hash = (hash ^ zone.minZ()) * 1099511628211L;
				hash = (hash ^ zone.maxX()) * 1099511628211L;
				hash = (hash ^ zone.maxZ()) * 1099511628211L;
			}
		} else if (this.selected != null) {
			hash = (hash ^ this.selected.id()) * 1099511628211L;
			int index = 0;
			for (CustomPhaseJunction.Phase phase : this.selected.phases()) {
				// 下标也要进哈希：两条相位名字/秒数/颜色完全一样时，交换后否则认不出顺序变了
				hash = (hash ^ index++) * 1099511628211L;
				hash = (hash ^ phase.name().hashCode()) * 1099511628211L;
				hash = (hash ^ phase.seconds()) * 1099511628211L;
				hash = (hash ^ phase.color()) * 1099511628211L;
			}
		}
		return hash;
	}

	private void refreshList() {
		this.syncSelectedFromServer();
		this.invalidateOnPlatformChange();
		final String modeKey = this.mode + "|" + this.search;
		final long signature = listSignature();
		if (signature == this.listSignature && modeKey.equals(this.listSignatureMode)) {
			return;
		}
		this.listSignature = signature;
		this.listSignatureMode = modeKey;
		this.entries.clear();
		if (this.mode == Mode.JUNCTIONS || this.mode == Mode.DRAW_JUNCTION) {
			for (CustomPhaseJunction junction : this.sortedJunctions()) {
				if (this.search.isEmpty() || junction.name().toLowerCase(Locale.ENGLISH)
						.contains(this.search.toLowerCase(Locale.ENGLISH))) {
					this.entries.add(new Entry(junction.id(), -1, junction.name(), junction.color(), true, false));
				}
			}
		} else if (this.mode == Mode.AVOID_ZONES || this.mode == Mode.DRAW_AVOID
				|| this.mode == Mode.EDIT_AVOID) {
			// 按 MTR 站台顺序排（和路口列表同一套键）；Entry 里存的是它在存储表里的**真实下标**，
			// 后面编辑 / 删除 / 聚焦都直接拿它取对象，显示顺序怎么变都不影响操作。
			final List<CustomPhaseJunction.AvoidZone> all = CustomPhaseClientData.zones();
			for (CustomPhaseJunction.AvoidZone zone : this.sortedZones()) {
				if (!this.search.isEmpty() && !zone.name().toLowerCase(Locale.ENGLISH)
						.contains(this.search.toLowerCase(Locale.ENGLISH))) {
					continue;
				}
				final int index = all.indexOf(zone);
				if (index < 0) {
					continue;
				}
				// 避让区间是独立对象：行标题只有它自己的名字
				this.entries.add(new Entry(0L, index, zone.name(), zone.color(), false, true));
			}
		} else if (this.selected != null) {
			final List<CustomPhaseJunction.Phase> phases = this.selected.phases();
			for (int i = 0; i < phases.size(); i++) {
				final CustomPhaseJunction.Phase phase = phases.get(i);
				if (this.search.isEmpty() || phase.name().toLowerCase(Locale.ENGLISH)
						.contains(this.search.toLowerCase(Locale.ENGLISH))) {
					this.entries.add(new Entry(0L, i, (i + 1) + ". " + phase.name() + " " + phase.seconds() + "s",
							phase.color(), false, false));
				}
			}
		}
		final int items = this.itemsToShow();
		this.totalPages = this.entries.isEmpty() ? 1 : (int) Math.ceil((double) this.entries.size() / items);
		this.setPage(this.page);
	}

	/**
	 * 路口列表的显示顺序。
	 *
	 * <p>装了 MTR 且已经同步到站台表时，按 MTR 的站台顺序排（线路走向 → 线路内第几站 → 站台号），
	 * 这样列表读下来和列车沿线跑的顺序一致；没装 MTR、客户端数据还没到、或者 MTR 换了版本
	 * 导致站台 API 不可用时，一律退回服务端列表的原始顺序。</p>
	 *
	 * <p><b>只排显示用的副本</b>：{@code CustomPhaseClientData.junctions()} 的存放顺序、存档顺序都不动。</p>
	 */
	private List<CustomPhaseJunction> sortedJunctions() {
		final List<CustomPhaseJunction> junctions = new ArrayList<>(CustomPhaseClientData.junctions());
		if (!MTR4_LOADED || junctions.size() < 2) {
			return junctions;
		}
		try {
			final java.util.Comparator<CustomPhaseJunction> comparator = MtrPlatformOrder.comparator();
			if (comparator != null) {
				// List.sort 是稳定排序：站台键相同的路口保持原来的先后
				junctions.sort(comparator);
			}
		} catch (Throwable ignored) {
			// MTR 换了版本、类没加载起来：退回原始顺序，绝不把异常抛进界面
		}
		return junctions;
	}

	/**
	 * 避让区间列表的显示顺序：与路口列表同一套 MTR 站台顺序（框挂在哪座站台 → 线路 → 站序 → …）。
	 *
	 * <p>没装 MTR、客户端站台表还没到、或 MTR API 变了时一律退回存储顺序（= 创建顺序）。</p>
	 *
	 * <p><b>只排显示用的副本</b>：{@code CustomPhaseClientData.zones()} 的存放顺序、存档顺序都不动。</p>
	 */
	private List<CustomPhaseJunction.AvoidZone> sortedZones() {
		final List<CustomPhaseJunction.AvoidZone> zones = new ArrayList<>(CustomPhaseClientData.zones());
		if (!MTR4_LOADED || zones.size() < 2) {
			return zones;
		}
		try {
			final java.util.Comparator<CustomPhaseJunction.AvoidZone> comparator = MtrPlatformOrder.zoneComparator();
			if (comparator != null) {
				// List.sort 是稳定排序：键相同的区间保持原来的先后
				zones.sort(comparator);
			}
		} catch (Throwable ignored) {
			// MTR 换了版本、类没加载起来：退回原始顺序，绝不把异常抛进界面
		}
		return zones;
	}

	/**
	 * MTR 的站台表是异步同步过来的：指纹一变就把列表签名作废，下一帧按新站台顺序重排。
	 * 没装 MTR 时这一句连类都不会去加载。
	 */
	private void invalidateOnPlatformChange() {
		if (!MTR4_LOADED) {
			return;
		}
		try {
			final long signature = MtrPlatformOrder.signature();
			if (signature != this.platformSignature) {
				this.platformSignature = signature;
				this.listSignature = Long.MIN_VALUE;
			}
		} catch (Throwable ignored) {
			// 站台 API 不可用：保持当前顺序
		}
	}

	/**
	 * 服务端刚推了新表时，把手里这份路口副本换成新的。
	 *
	 * <p>只在列表/一级界面同步：正在编辑单条相位时（有 phaseDraft）保留本地改了一半的灯态。</p>
	 */
	private void syncSelectedFromServer() {
		final int revision = CustomPhaseClientData.revision();
		if (revision == this.seenRevision) {
			return;
		}
		this.seenRevision = revision;
		if (this.selected == null || this.phaseDraft != null || this.avoidDraft != null) {
			return;
		}
		final CustomPhaseJunction fresh = CustomPhaseClientData.data().byId(this.selected.id());
		if (fresh == null) {
			this.selected = null;
			this.phaseIndex = -1;
			this.mode = Mode.JUNCTIONS;
			this.layout();
			return;
		}
		this.selected = fresh.copy();
		this.listSignature = Long.MIN_VALUE;
	}

	// ---------------------------------------------------------------- 列表回调

	private CustomPhaseJunction findJunction(long id) {
		for (CustomPhaseJunction junction : CustomPhaseClientData.junctions()) {
			if (junction.id() == id) {
				return junction;
			}
		}
		return null;
	}

	/** 聚焦：居中 + 缩放到至少 8 像素 / 格（口径与 MTR 的聚焦按钮相同）。路口行与避让行共用。 */
	private void onFocus(Entry entry) {
		if (entry.avoid()) {
			final List<CustomPhaseJunction.AvoidZone> zones = CustomPhaseClientData.zones();
			if (entry.phaseIndex() >= 0 && entry.phaseIndex() < zones.size()) {
				final CustomPhaseJunction.AvoidZone zone = zones.get(entry.phaseIndex());
				this.focusOn(zone.minX(), zone.minZ(), zone.maxX(), zone.maxZ());
			}
			return;
		}
		if (this.mode != Mode.JUNCTIONS) {
			return;
		}
		final CustomPhaseJunction junction = findJunction(entry.junctionId());
		if (junction != null) {
			this.focusOn(junction.minX(), junction.minZ(), junction.maxX(), junction.maxZ());
		}
	}

	/**
	 * 把地图对准一个矩形（路口或避让区间）：中心落在矩形中心，缩放口径与 MTR 的
	 * {@code WidgetMap.find} 完全一致——只保证“至少 8 像素 / 格”，玩家已经比这更近时保持原缩放
	 * （MTR 第 278–282 行：{@code centerX = position.getX(); centerZ = position.getZ(); scale = Math.max(8, scale);}）。
	 *
	 * <p>{@code scale} 本来就夹在 1/128–64 之间，取 {@code max(8)} 之后仍落在区间内，不需要再夹一次。
	 * 只改视图参数，不动任何数据。</p>
	 */
	private void focusOn(int minX, int minZ, int maxX, int maxZ) {
		final double centerX = (minX + maxX + 1) / 2.0D;
		final double centerZ = (minZ + maxZ + 1) / 2.0D;
		this.scale = Math.max(8.0D, this.scale);
		this.centerOn(centerX, centerZ);
	}

	/**
	 * 相位上移 / 下移：与相邻相位交换；按住 Shift 直接移到首位 / 末位（MTR 仪表板就是这么做的）。
	 *
	 * <p>相位顺序就是周期顺序，所以改完要整份回传服务端；本地先改、先重画，服务端回声到了再对齐。</p>
	 */
	private void onMovePhase(Entry entry, int direction) {
		if (this.selected == null || entry.phaseIndex() < 0) {
			return;
		}
		final List<CustomPhaseJunction.Phase> phases = this.selected.phases();
		final int index = entry.phaseIndex();
		if (index < 0 || index >= phases.size()) {
			return;
		}
		final int target = Screen.hasShiftDown() ? (direction < 0 ? 0 : phases.size() - 1) : index + direction;
		if (target < 0 || target >= phases.size() || target == index) {
			return;
		}
		final CustomPhaseJunction.Phase moving = phases.remove(index);
		phases.add(target, moving);
		this.selected.invalidate();
		CustomPhaseClientData.sendUpdate(this.selected.copy());
		// 相位编号写在行标题里，顺序一变整张表都要重建
		this.listSignature = Long.MIN_VALUE;
		this.refreshList();
	}

	private void onDrawArea(Entry entry) {
		if (this.mode != Mode.JUNCTIONS) {
			return;
		}
		final CustomPhaseJunction junction = findJunction(entry.junctionId());
		if (junction != null) {
			this.centerOn((junction.minX() + junction.maxX()) / 2.0D, (junction.minZ() + junction.maxZ()) / 2.0D);
			this.beginJunctionDraft(junction.copy(), true);
		}
	}

	private void onEdit(Entry entry) {
		if (entry.avoid()) {
			this.beginAvoidEdit(entry.phaseIndex());
			return;
		}
		if (this.mode == Mode.JUNCTIONS) {
			final CustomPhaseJunction junction = findJunction(entry.junctionId());
			if (junction != null) {
				this.enterJunction(junction);
			}
		} else if (this.selected != null && entry.phaseIndex() >= 0
				&& entry.phaseIndex() < this.selected.phases().size()) {
			this.beginPhaseDraft(entry.phaseIndex());
		}
	}

	private void onDelete(Entry entry) {
		if (entry.avoid()) {
			final List<CustomPhaseJunction.AvoidZone> zones = CustomPhaseClientData.zones();
			if (entry.phaseIndex() >= 0 && entry.phaseIndex() < zones.size()) {
				final String name = zones.get(entry.phaseIndex()).name();
				final int id = zones.get(entry.phaseIndex()).id();
				Minecraft.getInstance().setScreen(new PhaseDeleteScreen(this, name, () -> {
					CustomPhaseClientData.sendZoneDelete(id);
					this.listSignature = Long.MIN_VALUE;
				}));
			}
			return;
		}
		if (this.mode == Mode.JUNCTIONS) {
			final CustomPhaseJunction junction = findJunction(entry.junctionId());
			final String name = junction == null ? entry.label() : junction.name();
			final int id = (int) entry.junctionId();
			Minecraft.getInstance().setScreen(new PhaseDeleteScreen(this, name,
					() -> CustomPhaseClientData.sendDelete(id)));
		} else if (this.selected != null && entry.phaseIndex() >= 0
				&& entry.phaseIndex() < this.selected.phases().size()) {
			this.selected.phases().remove(entry.phaseIndex());
			this.selected.invalidate();
			this.refreshList();
			CustomPhaseClientData.sendUpdate(this.selected.copy());
		}
	}

	// ---------------------------------------------------------------- 一级：路口

	private void onAdd() {
		final int centerX = this.worldX(PANEL + this.mapWidth() / 2.0D);
		final int centerZ = this.worldZ(this.height / 2.0D);
		if (this.mode == Mode.JUNCTIONS) {
			this.beginJunctionDraft(new CustomPhaseJunction(-1,
					"路口" + (CustomPhaseClientData.junctions().size() + 1), DEFAULT_COLOR, centerX, centerZ,
					centerX, centerZ), false);
		} else if (this.mode == Mode.PHASES && this.selected != null) {
			this.beginPhaseDraft(-1);
		} else if (this.mode == Mode.AVOID_ZONES) {
			// 和路口一样：先给一个“没有框”的草稿，划完框「完成」才可用（MTR 也是画完区域才让点 done）
			this.beginAvoidDraft(new CustomPhaseJunction.AvoidZone(-1,
					"避让区间" + (CustomPhaseClientData.zones().size() + 1), DEFAULT_COLOR, centerX, centerZ,
					centerX, centerZ), -1);
		}
	}

	private void beginJunctionDraft(CustomPhaseJunction junction, boolean existing) {
		this.draft = junction;
		this.draftExisting = existing;
		this.hasRect = existing;
		this.mode = Mode.DRAW_JUNCTION;
		this.nameField.setValue(junction.name());
		this.color = junction.color();
		this.layout();
	}

	// ---------------------------------------------------------------- 避让区间（独立于路口）

	/**
	 * 在地图上新建一个避让区间。
	 *
	 * @param index 已有区间的下标（重划范围用），-1 = 新建
	 */
	private void beginAvoidDraft(CustomPhaseJunction.AvoidZone zone, int index) {
		this.avoidDraft = zone;
		this.avoidIndex = index;
		this.hasRect = false;
		this.mode = Mode.DRAW_AVOID;
		this.nameField.setValue(zone.name());
		this.color = zone.color();
		this.layout();
	}

	/**
	 * 编辑避让区间：名字、颜色、框都能改。
	 *
	 * <p>照「编辑相位」的做法：进编辑态之后地图仍然可操作（相位那边是点灯改状态，这里是直接
	 * 重新拉一个框）。地图先居中到这个框上，免得框在屏幕外；只是点了一下没拖动时，松手会把
	 * 原来的框恢复回来（不会把区间缩成 1 格）。</p>
	 */
	private void beginAvoidEdit(int index) {
		final List<CustomPhaseJunction.AvoidZone> zones = CustomPhaseClientData.zones();
		if (index < 0 || index >= zones.size()) {
			return;
		}
		this.avoidDraft = zones.get(index).copy();
		this.avoidIndex = index;
		this.hasRect = true;
		this.mode = Mode.EDIT_AVOID;
		this.avoidEditFromX = this.avoidDraft.minX();
		this.avoidEditFromZ = this.avoidDraft.minZ();
		this.avoidEditToX = this.avoidDraft.maxX();
		this.avoidEditToZ = this.avoidDraft.maxZ();
		this.centerOn((this.avoidDraft.minX() + this.avoidDraft.maxX()) / 2.0D,
				(this.avoidDraft.minZ() + this.avoidDraft.maxZ()) / 2.0D);
		this.nameField.setValue(this.avoidDraft.name());
		this.color = this.avoidDraft.color();
		this.layout();
	}

	private void commitAvoid() {
		if (this.avoidDraft == null || !this.hasRect) {
			return;
		}
		if (this.avoidDraft.name().trim().isEmpty()) {
			this.avoidDraft.setName("避让区间" + (CustomPhaseClientData.zones().size() + 1));
		}
		final List<CustomPhaseJunction.AvoidZone> zones = CustomPhaseClientData.zones();
		if (this.avoidIndex >= 0 && this.avoidIndex < zones.size()) {
			// 改的是已有区间：带着原来的 id 回购，服务端按 id 覆盖
			final CustomPhaseJunction.AvoidZone kept = this.avoidDraft.copy();
			kept.setId(zones.get(this.avoidIndex).id());
			CustomPhaseClientData.sendZoneUpdate(kept);
		} else if (zones.size() < CustomPhaseJunction.MAX_AVOID_ZONES) {
			CustomPhaseClientData.sendZoneCreate(this.avoidDraft.copy());
		} else {
			return;
		}
		this.avoidDraft = null;
		this.avoidIndex = -1;
		this.hasRect = false;
		this.mode = Mode.AVOID_ZONES;
		this.listSignature = Long.MIN_VALUE;
		this.layout();
	}

	private void enterJunction(CustomPhaseJunction junction) {
		this.selected = junction.copy();
		this.phaseDraft = null;
		this.phaseIndex = -1;
		this.lights.clear();
		// 地图中心不在这个路口里时先挪过去：相位页只扫地图中心这一片灯位
		if (!junction.contains((int) Math.floor(this.centerX), (int) Math.floor(this.centerZ))) {
			this.centerOn((junction.minX() + junction.maxX() + 1) / 2.0D,
					(junction.minZ() + junction.maxZ() + 1) / 2.0D);
		}
		this.mode = Mode.PHASES;
		this.layout();
	}

	private void onDone() {
		switch (this.mode) {
			case DRAW_JUNCTION -> this.commitJunction();
			case CREATE_PHASE, EDIT_PHASE -> this.commitPhase();
			case DRAW_AVOID, EDIT_AVOID -> this.commitAvoid();
			case PHASES, AVOID_ZONES -> this.applyAndExit();
			default -> {
			}
		}
	}

	private void commitJunction() {
		if (this.draft == null || !this.hasRect) {
			return;
		}
		if (this.draft.name() == null || this.draft.name().trim().isEmpty()) {
			this.draft.setName("路口" + (CustomPhaseClientData.junctions().size() + 1));
		}
		if (this.draftExisting) {
			CustomPhaseClientData.sendUpdate(this.draft.copy());
		} else {
			CustomPhaseClientData.sendCreate(this.draft.copy());
		}
		this.draft = null;
		this.draftExisting = false;
		this.hasRect = false;
		this.mode = Mode.JUNCTIONS;
		this.layout();
	}

	private void onCancel() {
		if (this.mode == Mode.DRAW_JUNCTION) {
			this.draft = null;
			this.draftExisting = false;
			this.hasRect = false;
			this.mode = Mode.JUNCTIONS;
			this.layout();
		} else if (this.mode == Mode.DRAW_AVOID || this.mode == Mode.EDIT_AVOID) {
			this.avoidDraft = null;
			this.avoidIndex = -1;
			this.hasRect = false;
			this.mode = Mode.AVOID_ZONES;
			this.listSignature = Long.MIN_VALUE;
			this.layout();
		}
	}

	/**
	 * 顶部页签切换：进「相位」或「避让」。
	 *
	 * <p>切走之前先把手上这一层收干净：草稿丢掉、已改的相位 / 避让表先应用出去，
	 * 免得切页签把改了一半的东西弄丢。</p>
	 */
	private void switchTab(Mode target) {
		if (target != Mode.JUNCTIONS && target != Mode.AVOID_ZONES) {
			return;
		}
		if (this.mode == target) {
			return;
		}
		// 相位编辑里点「相位」：先回到这个路口的相位列表，和以前一样
		if (target == Mode.JUNCTIONS && (this.mode == Mode.CREATE_PHASE || this.mode == Mode.EDIT_PHASE)) {
			this.phaseDraft = null;
			this.phaseIndex = -1;
			this.lights.clear();
			this.mode = Mode.PHASES;
			this.listSignature = Long.MIN_VALUE;
			this.layout();
			return;
		}
		if (this.mode == Mode.PHASES || this.mode == Mode.AVOID_ZONES) {
			this.applySelected();
		}
		this.draft = null;
		this.draftExisting = false;
		this.phaseDraft = null;
		this.phaseIndex = -1;
		this.avoidDraft = null;
		this.avoidIndex = -1;
		this.hasRect = false;
		this.selected = null;
		this.lights.clear();
		this.mode = target;
		this.listSignature = Long.MIN_VALUE;
		this.layout();
	}

	// ---------------------------------------------------------------- 二级：相位

	private void beginPhaseDraft(int index) {
		if (this.selected == null) {
			return;
		}
		if (index >= 0 && index < this.selected.phases().size()) {
			this.phaseIndex = index;
			this.phaseDraft = this.selected.phases().get(index).copy();
		} else {
			this.phaseIndex = -1;
			this.phaseDraft = new CustomPhaseJunction.Phase("相位" + (this.selected.phases().size() + 1),
					DEFAULT_COLOR, 30);
			// 接着上一个相位往下排：新相位默认继承上一相位的红/绿，保证操作连贯
			if (!this.selected.phases().isEmpty()) {
				final CustomPhaseJunction.Phase previous = this.selected.phases()
						.get(this.selected.phases().size() - 1);
				this.phaseDraft.green().addAll(previous.green());
				this.phaseDraft.red().addAll(previous.red());
				this.phaseDraft.off().addAll(previous.off());
			}
		}
		this.mode = index >= 0 ? Mode.EDIT_PHASE : Mode.CREATE_PHASE;
		this.nameField.setValue(this.phaseDraft.name());
		this.secondsField.setValue(Integer.toString(this.phaseDraft.seconds()));
		this.color = this.phaseDraft.color();
		this.scanLights(this.selected);
		// 空路口的第一相位默认全部为红：先给出一片全停，再逐格放行；
		// 之后的相位照旧继承上一相位，改动量最小。
		if (index < 0 && this.selected.phases().isEmpty()) {
			for (LightMark light : this.lights.values()) {
				this.phaseDraft.setState(CustomPhaseJunction.columnKey(light.x(), light.z()),
						CustomPhaseJunction.LIGHT_RED);
			}
		}
		this.layout();
	}

	private void commitPhase() {
		if (this.selected == null || this.phaseDraft == null) {
			return;
		}
		if (this.phaseDraft.name() == null || this.phaseDraft.name().trim().isEmpty()) {
			this.phaseDraft.setName("相位" + (this.selected.phases().size() + 1));
		}
		if (this.phaseIndex >= 0 && this.phaseIndex < this.selected.phases().size()) {
			this.selected.phases().set(this.phaseIndex, this.phaseDraft.copy());
		} else {
			this.selected.phases().add(this.phaseDraft.copy());
		}
		this.selected.invalidate();
		// 「完成」= 立刻把当前路口整份相位表应用出去
		CustomPhaseClientData.sendUpdate(this.selected.copy());
		this.phaseDraft = null;
		this.phaseIndex = -1;
		this.lights.clear();
		this.mode = Mode.PHASES;
		this.layout();
	}

	private void applyAndExit() {
		this.applySelected();
		this.selected = null;
		this.phaseDraft = null;
		this.phaseIndex = -1;
		this.lights.clear();
		this.mode = Mode.JUNCTIONS;
		this.layout();
	}

	private void applySelected() {
		if (this.selected != null) {
			CustomPhaseClientData.sendUpdate(this.selected.copy());
		}
	}

	private boolean isPhaseEditing() {
		return this.mode == Mode.CREATE_PHASE || this.mode == Mode.EDIT_PHASE;
	}

	private void openColor() {
		if (!isPhaseEditing() && this.mode != Mode.DRAW_JUNCTION && !isAvoidEditing()
				&& this.mode != Mode.DRAW_AVOID) {
			return;
		}
		Minecraft.getInstance().setScreen(new PhaseColorScreen(this, this.color, picked -> {
			this.color = picked;
			if (this.phaseDraft != null) {
				this.phaseDraft.setColor(picked);
			} else if (this.draft != null) {
				this.draft.setColor(picked);
			} else if (this.avoidDraft != null) {
				this.avoidDraft.setColor(picked);
			}
		}));
	}

	private boolean isAvoidEditing() {
		return this.mode == Mode.EDIT_AVOID;
	}

	// ---------------------------------------------------------------- 灯位扫描

	/** 扫描路口范围内的相位 5 灯头（车道灯 + 人行灯），记录坐标与朝向。 */
	private void scanLights(CustomPhaseJunction junction) {
		this.lights.clear();
		this.lightsChunkX = ((int) Math.floor(this.centerX)) >> 4;
		this.lightsChunkZ = ((int) Math.floor(this.centerZ)) >> 4;
		collectLights(junction, this.lights);
	}

	/** 一级地图用：把所有路口的相位 5 灯头缓存下来，路口表变了、或地图挪过一段才重扫。 */
	private void ensureAllLights() {
		final List<CustomPhaseJunction> junctions = CustomPhaseClientData.junctions();
		final LocalPlayer player = Minecraft.getInstance().player;
		// 灯位按地图中心取一片，而不是按路口面积整片扫：路口再大，扫描量也是固定的。
		final int chunkCenterX = ((int) Math.floor(this.centerX)) >> 4;
		final int chunkCenterZ = ((int) Math.floor(this.centerZ)) >> 4;
		// 玩家附近再以 32 格为一个缓存块：走一段才重扫一次附近那圈参照灯
		final int aroundX = player == null ? 0 : (player.getBlockX() / 32) * 32;
		final int aroundZ = player == null ? 0 : (player.getBlockZ() / 32) * 32;
		long signature = 1469598103934665603L;
		signature = (signature ^ chunkCenterX) * 1099511628211L;
		signature = (signature ^ chunkCenterZ) * 1099511628211L;
		signature = (signature ^ aroundX) * 1099511628211L;
		signature = (signature ^ aroundZ) * 1099511628211L;
		for (CustomPhaseJunction junction : junctions) {
			signature = (signature ^ junction.id()) * 1099511628211L;
			signature = (signature ^ junction.minX()) * 1099511628211L;
			signature = (signature ^ junction.minZ()) * 1099511628211L;
			signature = (signature ^ junction.maxX()) * 1099511628211L;
			signature = (signature ^ junction.maxZ()) * 1099511628211L;
		}
		if (signature == this.allLightsSignature) {
			return;
		}
		this.allLightsSignature = signature;
		this.allLights.clear();
		for (CustomPhaseJunction junction : junctions) {
			collectLights(junction, this.allLights);
		}
		// 玩家附近（没有划进任何路口也算）的相位 5 灯头也扫出来，方便对照
		final Level level = Minecraft.getInstance().level;
		if (player != null && level != null) {
			final Map<Long, LightMark> nearby = new LinkedHashMap<>();
			scanWindow(level, aroundX - NEARBY_HALF, aroundZ - NEARBY_HALF, aroundX + NEARBY_HALF,
					aroundZ + NEARBY_HALF, nearby);
			for (Map.Entry<Long, LightMark> entry : nearby.entrySet()) {
				this.allLights.putIfAbsent(entry.getKey(), entry.getValue());
			}
		}
	}

	private void collectLights(CustomPhaseJunction junction, Map<Long, LightMark> target) {
		final Level level = Minecraft.getInstance().level;
		if (level == null) {
			return;
		}
		final int centerX = (int) Math.floor(this.centerX);
		final int centerZ = (int) Math.floor(this.centerZ);
		final int x0 = Math.max(junction.minX(), centerX - SCAN_HALF);
		final int x1 = Math.min(junction.maxX(), centerX + SCAN_HALF);
		final int z0 = Math.max(junction.minZ(), centerZ - SCAN_HALF);
		final int z1 = Math.min(junction.maxZ(), centerZ + SCAN_HALF);
		if (x1 < x0 || z1 < z0) {
			return;
		}
		scanWindow(level, x0, z0, x1, z1, target);
	}

	/**
	 * 扫一片 (x, z) 矩形里的灯位：按区块遍历已加载的方块实体，比逐格查方块快得多，
	 * 所以路口范围可以任意大。每列只取一盏灯（同一列上下多盏取最下面那盏）。只收相位 5 的灯头。
	 */
	private void scanWindow(Level level, int x0, int z0, int x1, int z1, Map<Long, LightMark> target) {
		final var source = level.getChunkSource();
		for (int chunkX = x0 >> 4; chunkX <= x1 >> 4; chunkX++) {
			for (int chunkZ = z0 >> 4; chunkZ <= z1 >> 4; chunkZ++) {
				final var chunk = source.getChunk(chunkX, chunkZ,
						net.minecraft.world.level.chunk.ChunkStatus.FULL, false);
				if (!(chunk instanceof net.minecraft.world.level.chunk.LevelChunk levelChunk)) {
					continue;
				}
				for (var entity : levelChunk.getBlockEntities().values()) {
					final BlockPos pos = entity.getBlockPos();
					if (pos.getX() < x0 || pos.getX() > x1 || pos.getZ() < z0 || pos.getZ() > z1) {
						continue;
					}
					final LightMark mark = lightMarkAt(level, pos);
					if (mark == null) {
						continue;
					}
					final long key = CustomPhaseJunction.columnKey(mark.x(), mark.z());
					final LightMark previous = target.get(key);
					if (previous == null || mark.y() < previous.y()) {
						target.put(key, mark);
					}
				}
			}
		}
	}

	/** 这一格是不是参与自定义相位的相位 5 灯头；是就返回它的灯位标记。 */
	private LightMark lightMarkAt(Level level, BlockPos pos) {
		final BlockState state = level.getBlockState(pos);
		final boolean pedestrian;
		final TrafficLightPlan.Function function;
		if (state.getBlock() instanceof TrafficLightPlanBlock plan) {
			if (plan.preset() != TrafficLightPlan.FLASHING_PRESET) {
				return null;
			}
			pedestrian = false;
			function = plan.function();
		} else if (state.getBlock() instanceof TrafficLightR2PlanBlock ped) {
			if (ped.preset() != TrafficLightPlan.FLASHING_PRESET) {
				return null;
			}
			pedestrian = true;
			function = TrafficLightPlan.Function.STRAIGHT;
		} else {
			return null;
		}
		if (!state.hasProperty(HorizontalDirectionalBlock.FACING)) {
			return null;
		}
		final Direction facing = state.getValue(HorizontalDirectionalBlock.FACING);
		return new LightMark(pos.getX(), pos.getY(), pos.getZ(), facing, function,
				(TrafficLightC3Block) state.getBlock(), pedestrian);
	}

	// ---------------------------------------------------------------- 灯位 / 地图绘制

	private int phaseColor(int state, boolean pedestrian) {
		if (pedestrian) {
			// 人行灯的“闪”是黄色 88 亮灭，格子上按黄闪色显示；只有“关”是灰
			return switch (state) {
				case CustomPhaseJunction.LIGHT_GREEN -> ARGB_GREEN;
				case CustomPhaseJunction.LIGHT_RED -> ARGB_RED;
				case CustomPhaseJunction.LIGHT_OFF -> ARGB_GRAY;
				default -> ARGB_AMBER;
			};
		}
		return switch (state) {
			case CustomPhaseJunction.LIGHT_GREEN -> ARGB_GREEN;
			case CustomPhaseJunction.LIGHT_RED -> ARGB_RED;
			case CustomPhaseJunction.LIGHT_OFF -> ARGB_GRAY;
			default -> ARGB_AMBER;
		};
	}

	/**
	 * 灯位像素：按方块的世界坐标投影画实心方块，尺寸严格跟着地图缩放走，
	 * 外面一圈白边（灯罩那一侧是隔开一段的双线），像素够大时在里面画这道灯的方向箭头或行人图标。
	 */
	private void drawLightMarker(GuiGraphics guiGraphics, LightMark light, int markerColor, boolean hovered) {
		final double x1 = this.projectX(light.x());
		final double z1 = this.projectY(light.z());
		final double x2 = this.projectX(light.x() + 1);
		final double z2 = this.projectY(light.z() + 1);
		// 复用上面已经算好的两个角点投影，别重复投影（每帧每盏灯省 2 次）
		double centerX = (x1 + x2) / 2.0D;
		double centerY = (z1 + z2) / 2.0D;
		if (centerX < PANEL - 8 || centerX > this.width + 8 || centerY < -8 || centerY > this.height + 8) {
			return;
		}
		double halfWidth = Math.max(0.5D, Math.abs(x2 - x1) / 2.0D);
		double halfHeight = Math.max(0.5D, Math.abs(z2 - z1) / 2.0D);
		if (hovered) {
			// 悬浮放大 10%
			halfWidth *= 1.1D;
			halfHeight *= 1.1D;
		}
		double left = Math.max(PANEL, centerX - halfWidth);
		double right = Math.min(this.width, centerX + halfWidth);
		double top = Math.max(0.0D, centerY - halfHeight);
		double bottom = Math.min(this.height, centerY + halfHeight);
		if (right <= left || bottom <= top) {
			return;
		}
		centerX = (left + right) / 2.0D;
		centerY = (top + bottom) / 2.0D;
		fill(guiGraphics, left, top, right, bottom, markerColor);

		final double size = Math.min(right - left, bottom - top);
		if (size < 4.0D) {
			return;
		}
		// 白边：size 的 4%，最少 1 像素
		final double line = Math.max(1.0D, Math.ceil(size * 0.04D));
		final double gap = Math.max(1.0D, Math.ceil(size * 0.06D));
		fill(guiGraphics, left, top, right, top + line, ARGB_WHITE);
		fill(guiGraphics, left, bottom - line, right, bottom, ARGB_WHITE);
		fill(guiGraphics, left, top, left + line, bottom, ARGB_WHITE);
		fill(guiGraphics, right - line, top, right, bottom, ARGB_WHITE);
		// 灯罩那一侧：两条细线，中间留一条缝
		switch (light.facing()) {
			case NORTH -> {
				fill(guiGraphics, left, top, right, top + line, ARGB_WHITE);
				final double inner = top + line + gap;
				if (inner + line <= bottom) {
					fill(guiGraphics, left, inner, right, inner + line, ARGB_WHITE);
				}
			}
			case SOUTH -> {
				fill(guiGraphics, left, bottom - line, right, bottom, ARGB_WHITE);
				final double inner = bottom - line - gap - line;
				if (inner >= top) {
					fill(guiGraphics, left, inner, right, inner + line, ARGB_WHITE);
				}
			}
			case WEST -> {
				fill(guiGraphics, left, top, left + line, bottom, ARGB_WHITE);
				final double inner = left + line + gap;
				if (inner + line <= right) {
					fill(guiGraphics, inner, top, inner + line, bottom, ARGB_WHITE);
				}
			}
			case EAST -> {
				fill(guiGraphics, right - line, top, right, bottom, ARGB_WHITE);
				final double inner = right - line - gap - line;
				if (inner >= left) {
					fill(guiGraphics, inner, top, inner + line, bottom, ARGB_WHITE);
				}
			}
			default -> {
			}
		}
		if (size < 9.0D) {
			return;
		}
		if (light.pedestrian()) {
			this.drawPersonIcon(guiGraphics, light, centerX, centerY, size);
		} else {
			this.drawFunctionArrow(guiGraphics, light, centerX, centerY, size);
		}
	}

	/**
	 * 人行灯像素里的图标：一个行走的人形（就是绿灯灯面上的那个绿人）。
	 * 红灯、绿灯像素画的是同一个人形，只靠像素底色区分红绿。
	 *
	 * <p>朝向和其他像素一致：人形跟着灯的 FACING 转，头朝“车流来的方向”的反面
	 * （和箭头用的 {@code ux/uz} 是同一套坐标系），四个朝向各转 0 / 90 / 180 / 270 度。</p>
	 */
	private void drawPersonIcon(GuiGraphics guiGraphics, LightMark light, double centerX, double centerY,
			double size) {
		final int quarters = personQuarters(light.facing());
		final double head = Math.max(2.0D, Math.round(size * 0.15D));
		final double[] headCenter = rotatePixel(0.0D, -size * 0.33D, quarters);
		final double headX = centerX + headCenter[0];
		final double headY = centerY + headCenter[1];
		fill(guiGraphics, headX - head / 2.0D, headY - head / 2.0D, headX + head / 2.0D, headY + head / 2.0D,
				ARGB_WHITE);
		final double thickness = Math.max(1.0D, Math.round(size * 0.045D));
		personStrokeRotated(guiGraphics, centerX, centerY, 0.0D, -size * 0.19D, 0.0D, size * 0.02D, thickness,
				quarters);
		personStrokeRotated(guiGraphics, centerX, centerY, size * 0.03D, -size * 0.16D, size * 0.13D,
				size * 0.01D, thickness, quarters);
		personStrokeRotated(guiGraphics, centerX, centerY, -size * 0.03D, -size * 0.16D, -size * 0.17D,
				-size * 0.05D, thickness, quarters);
		personStrokeRotated(guiGraphics, centerX, centerY, size * 0.02D, size * 0.02D, size * 0.12D,
				size * 0.32D, thickness, quarters);
		personStrokeRotated(guiGraphics, centerX, centerY, -size * 0.02D, size * 0.02D, -size * 0.16D,
				size * 0.20D, thickness, quarters);
	}

	/** 人形要顺时针转几个 90 度：让头朝车流方向（与箭头一致）。 */
	private static int personQuarters(Direction facing) {
		if (facing.getStepZ() < 0) {
			return 2;
		}
		if (facing.getStepZ() > 0) {
			return 0;
		}
		return facing.getStepX() > 0 ? 3 : 1;
	}

	/** 屏幕偏移按 90 度的整数倍顺时针旋转（GUI 坐标，y 向下）。 */
	private static double[] rotatePixel(double dx, double dy, int quarters) {
		double x = dx;
		double y = dy;
		for (int i = 0; i < (quarters & 3); i++) {
			final double nx = -y;
			final double ny = x;
			x = nx;
			y = ny;
		}
		return new double[] { x, y };
	}

	/** 先在“人形自己的坐标”里给两端点，再整体旋转后逐像素画。 */
	private void personStrokeRotated(GuiGraphics guiGraphics, double centerX, double centerY, double dx1, double dy1,
			double dx2, double dy2, double thickness, int quarters) {
		final double[] a = rotatePixel(dx1, dy1, quarters);
		final double[] b = rotatePixel(dx2, dy2, quarters);
		personStroke(guiGraphics, centerX + a[0], centerY + a[1], centerX + b[0], centerY + b[1], thickness);
	}

	/** 用一串小方块画一根粗线（屏幕坐标，不旋转）：小尺寸下比斜矩形稳，不会漏像素。 */
	private void personStroke(GuiGraphics guiGraphics, double x1, double y1, double x2, double y2, double thickness) {
		final int steps = Math.max(1, (int) Math.round(Math.max(Math.abs(x2 - x1), Math.abs(y2 - y1))));
		final double half = Math.max(0.5D, thickness / 2.0D);
		for (int i = 0; i <= steps; i++) {
			final double t = i / (double) steps;
			final double x = x1 + (x2 - x1) * t;
			final double y = y1 + (y2 - y1) * t;
			fill(guiGraphics, x - half, y - half, x + half, y + half, ARGB_WHITE);
		}
	}

	/**
	 * 像素里的箭头按这道灯的功能画（和灯模特上的箭头一致）：
	 * 直行 = 直箭头，左转 / 右转 = 拐弯箭头，掉头 = U 形箭头；方向跟随灯的朝向旋转。
	 */
	private void drawFunctionArrow(GuiGraphics guiGraphics, LightMark light, double centerX, double centerY,
			double size) {
		final double fx = light.facing().getStepX();
		final double fz = light.facing().getStepZ();
		if (fx == 0.0D && fz == 0.0D) {
			return;
		}
		// forward = 车流方向（与灯朝向相反）；left = 顺着车流看过去的左手边
		final double ux = -fx;
		final double uz = -fz;
		final double lx = uz;
		final double lz = -ux;
		switch (light.function()) {
			case LEFT -> drawTurnArrow(guiGraphics, centerX, centerY, ux, uz, size, 1.0D);
			case RIGHT -> drawTurnArrow(guiGraphics, centerX, centerY, ux, uz, size, -1.0D);
			case UTURN -> drawUturnArrow(guiGraphics, centerX, centerY, ux, uz, lx, lz, size);
			default -> drawStraightArrow(guiGraphics, centerX, centerY, ux, uz, size);
		}
	}

	private void drawStraightArrow(GuiGraphics guiGraphics, double cx, double cy, double ux, double uz, double size) {
		final double shaft = Math.max(1.0D, Math.round(size * 0.05D));
		cellBar(guiGraphics, cx, cy, ux, uz, -size * 0.32D, size * 0.08D, -shaft, shaft, ARGB_WHITE);
		cellBar(guiGraphics, cx, cy, ux, uz, size * 0.08D, size * 0.19D, -size * 0.12D, size * 0.12D, ARGB_WHITE);
		cellBar(guiGraphics, cx, cy, ux, uz, size * 0.19D, size * 0.28D, -size * 0.08D, size * 0.08D, ARGB_WHITE);
		cellBar(guiGraphics, cx, cy, ux, uz, size * 0.28D, size * 0.36D, -size * 0.04D, size * 0.04D, ARGB_WHITE);
	}

	/** direction = +1 左转，-1 右转。 */
	private void drawTurnArrow(GuiGraphics guiGraphics, double cx, double cy, double ux, double uz, double size,
			double direction) {
		final double thickness = Math.max(1.0D, Math.round(size * 0.05D));
		// 竖杆：从后方到拐点
		cellBar(guiGraphics, cx, cy, ux, uz, -size * 0.30D, size * 0.05D, -thickness, thickness, ARGB_WHITE);
		// 横向拐臂
		cellBar(guiGraphics, cx, cy, ux, uz, size * 0.05D - thickness, size * 0.05D + thickness,
				direction * 0.01D * size, direction * 0.17D * size, ARGB_WHITE);
		// 箭头：三级阶梯，指向侧面
		for (int step = 0; step < 3; step++) {
			final double from = direction * size * (0.17D + step * 0.055D);
			final double to = direction * size * (0.225D + step * 0.055D);
			final double half = Math.max(1.0D, Math.round(size * (0.12D - step * 0.035D)));
			cellBar(guiGraphics, cx, cy, ux, uz, size * 0.05D - half, size * 0.05D + half, Math.min(from, to),
					Math.max(from, to), ARGB_WHITE);
		}
	}

	/** U 形掉头箭头：右侧上行、顶部横梁、左侧下行，箭头在左、朝后（与灯面模型同向）。 */
	private void drawUturnArrow(GuiGraphics guiGraphics, double cx, double cy, double ux, double uz, double lx,
			double lz, double size) {
		final double thickness = Math.max(1.0D, Math.round(size * 0.05D));
		final double lane = size * 0.13D;
		// 右（-left）侧长柄，从后方一直上来
		cellBar(guiGraphics, cx, cy, ux, uz, -size * 0.26D, size * 0.12D, -lane - thickness, -lane + thickness,
				ARGB_WHITE);
		// 顶部横梁
		cellBar(guiGraphics, cx, cy, ux, uz, size * 0.12D - thickness, size * 0.12D + thickness, -lane - thickness,
				lane + thickness, ARGB_WHITE);
		// 左（+left）侧短柄，收到箭头处
		cellBar(guiGraphics, cx, cy, ux, uz, -size * 0.18D, size * 0.12D, lane - thickness, lane + thickness,
				ARGB_WHITE);
		// 箭头：三级阶梯，指向后方，落在左侧短柄末端
		for (int step = 0; step < 3; step++) {
			final double from = -size * (0.18D + step * 0.055D);
			final double to = -size * (0.235D + step * 0.055D);
			final double half = Math.max(1.0D, Math.round(size * (0.12D - step * 0.035D)));
			cellBar(guiGraphics, cx, cy, ux, uz, Math.min(from, to), Math.max(from, to), lane - half, lane + half,
					ARGB_WHITE);
		}
	}

	/** 在 (forward, left) 坐标系里画一个矩形：forward 从 a1 到 a2，left 从 b1 到 b2。 */
	private void cellBar(GuiGraphics guiGraphics, double cx, double cy, double ux, double uz, double a1, double a2,
			double b1, double b2, int argb) {
		final double lx = uz;
		final double lz = -ux;
		final double x1 = cx + ux * a1 + lx * b1;
		final double y1 = cy + uz * a1 + lz * b1;
		final double x2 = cx + ux * a2 + lx * b2;
		final double y2 = cy + uz * a2 + lz * b2;
		fill(guiGraphics, Math.min(x1, x2), Math.min(y1, y2), Math.max(x1, x2), Math.max(y1, y2), argb);
	}

	private static void fill(GuiGraphics guiGraphics, double x1, double y1, double x2, double y2, int argb) {
		final int left = (int) Math.round(x1);
		final int top = (int) Math.round(y1);
		final int right = (int) Math.round(x2);
		final int bottom = (int) Math.round(y2);
		if (right > left && bottom > top) {
			guiGraphics.fill(left, top, right, bottom, argb);
		}
	}

	private void drawMapRect(GuiGraphics guiGraphics, int worldX1, int worldZ1, int worldX2, int worldZ2,
			int argb) {
		final double x1 = Math.max(PANEL, this.projectX(worldX1));
		final double y1 = this.projectY(worldZ1);
		final double x2 = Math.min(this.width, this.projectX(worldX2));
		final double y2 = this.projectY(worldZ2);
		if (x2 <= x1 || y2 < 0 || y1 > this.height) {
			return;
		}
		fill(guiGraphics, x1, y1, x2, y2, argb);
	}

	private void drawMapOutline(GuiGraphics guiGraphics, int worldX1, int worldZ1, int worldX2, int worldZ2,
			int argb) {
		final double x1 = Math.max(PANEL, this.projectX(worldX1));
		final double y1 = Math.max(0.0D, this.projectY(worldZ1));
		final double x2 = Math.min(this.width, this.projectX(worldX2));
		final double y2 = Math.min(this.height, this.projectY(worldZ2));
		if (x2 <= x1 || y2 <= y1) {
			return;
		}
		fill(guiGraphics, x1, y1, x2, y1 + 1.0D, argb);
		fill(guiGraphics, x1, y2 - 1.0D, x2, y2, argb);
		fill(guiGraphics, x1, y1, x1 + 1.0D, y2, argb);
		fill(guiGraphics, x2 - 1.0D, y1, x2, y2, argb);
	}

	private boolean lightContains(LightMark light, double mouseX, double mouseY) {
		final double left = Math.min(this.projectX(light.x()), this.projectX(light.x() + 1));
		final double right = Math.max(this.projectX(light.x()), this.projectX(light.x() + 1));
		final double top = Math.min(this.projectY(light.z()), this.projectY(light.z() + 1));
		final double bottom = Math.max(this.projectY(light.z()), this.projectY(light.z() + 1));
		final double pad = 1.5D;
		return mouseX >= left - pad && mouseX <= right + pad && mouseY >= top - pad && mouseY <= bottom + pad;
	}

	/** 一级界面的实时灯色：绿 / 红 / 黄，黄闪的暗半周期与“关”都是灰；绿灯末 3 秒跟着灭-亮闪。 */
	private int liveLightColor(LightMark light) {
		final Level level = Minecraft.getInstance().level;
		if (level == null) {
			return ARGB_GRAY;
		}
		final long gameTime = level.getGameTime();
		final long key = CustomPhaseJunction.columnKey(light.x(), light.z());
		// 灯色只随世界 tick 变，渲染帧率是 20 tick/s 的好几倍：一 tick 内同一盏灯只算一次
		if (gameTime != this.liveColorCacheTick || this.liveColorCacheLightCount != this.allLights.size()) {
			this.liveColorCacheTick = gameTime;
			this.liveColorCacheLightCount = this.allLights.size();
			this.liveColorCache.clear();
		}
		final Integer cached = this.liveColorCache.get(key);
		if (cached != null) {
			return cached;
		}
		final int color = this.computeLiveLightColor(level, light, gameTime);
		this.liveColorCache.put(key, color);
		return color;
	}

	private int computeLiveLightColor(Level level, LightMark light, long gameTime) {
		final BlockPos pos = new BlockPos(light.x(), light.y(), light.z());
		Display display = CustomPhaseClientData.displayAt(level, pos, gameTime);
		int greenRemaining = -1;
		if (display == null) {
			final TrafficLightC3Block block = light.block();
			display = block == null ? Display.OFF : block.phaseAt(level, pos, gameTime);
			// 绿灯末段闪烁一律走带位置的版本：那里才会把这道灯的初始时间偏移算进去，
			// 否则地图上的小灯点会比世界里的灯早 / 晚几秒灭。
			greenRemaining = block == null ? -1 : block.greenRemainingAt(level, pos, gameTime);
		} else if (display.isGreenFamily()) {
			greenRemaining = CustomPhaseClientData.greenRemainingAt(level, pos, gameTime);
		}
		// 绿灯最后 3 秒的“灭”半段：小灯点跟着一起灭成灰，与世界里的灯同步
		if (GreenFlash.isDark(greenRemaining)) {
			return ARGB_GRAY;
		}
		final String name = display.getSerializedName();
		if (name.startsWith("green")) {
			return ARGB_GREEN;
		}
		if (name.startsWith("red")) {
			return ARGB_RED;
		}
		if ("yellow".equals(name)) {
			return ARGB_AMBER;
		}
		return ARGB_GRAY;
	}

	// ---------------------------------------------------------------- 灯态菜单

	private void openPopup(LightMark light, double mouseX, double mouseY) {
		if (this.phaseDraft == null || light == null || !isPhaseEditing()) {
			return;
		}
		this.popupLight = light;
		this.popupVisible = true;
		// 车灯和人行灯同一套四态：绿 / 红 / 闪 / 关（人行灯的“闪”就是黄色 88 亮灭）；
		// 这盏灯现在就是绿时，把“红”提到第一行
		this.popupRows = POPUP_ROWS;
		final long key = CustomPhaseJunction.columnKey(light.x(), light.z());
		this.popupOrder = this.phaseDraft.stateOf(key) == CustomPhaseJunction.LIGHT_GREEN
				? POPUP_ORDER_RED_FIRST : POPUP_ORDER_DEFAULT;
		this.popupX = Math.max(PANEL + 2, Math.min(this.width - POPUP_WIDTH - 2, mouseX));
		this.popupY = Math.max(2, Math.min(this.height - POPUP_ROW * this.popupRows - 2, mouseY));
	}

	private void closePopup() {
		this.popupVisible = false;
		this.popupLight = null;
	}

	private void applyPopupOption(int row) {
		final LightMark light = this.popupLight;
		closePopup();
		if (light == null || this.phaseDraft == null) {
			return;
		}
		final long key = CustomPhaseJunction.columnKey(light.x(), light.z());
		final int state = row >= 0 && row < this.popupOrder.length ? this.popupOrder[row] : -1;
		if (state >= 0) {
			this.phaseDraft.setState(key, state);
		}
	}

	private void drawPopup(GuiGraphics guiGraphics) {
		final int x = (int) this.popupX;
		final int y = (int) this.popupY;
		final int rows = this.popupRows;
		final int h = POPUP_ROW * rows;
		guiGraphics.fill(x, y, x + POPUP_WIDTH, y + h, 0xFF1E1E1E);
		guiGraphics.fill(x, y, x + POPUP_WIDTH, y + 1, 0xFF8A8A8A);
		guiGraphics.fill(x, y + h - 1, x + POPUP_WIDTH, y + h, 0xFF8A8A8A);
		guiGraphics.fill(x, y, x + 1, y + h, 0xFF8A8A8A);
		guiGraphics.fill(x + POPUP_WIDTH - 1, y, x + POPUP_WIDTH, y + h, 0xFF8A8A8A);
		for (int row = 1; row < rows; row++) {
			guiGraphics.fill(x + 4, y + row * POPUP_ROW, x + POPUP_WIDTH - 4, y + row * POPUP_ROW + 1, 0xFF565656);
		}
		for (int row = 0; row < rows; row++) {
			final int state = this.popupOrder[row];
			guiGraphics.fill(x + 6, y + row * POPUP_ROW + 5, x + 14, y + row * POPUP_ROW + 13, popupColor(state));
			guiGraphics.fill(x + 6, y + row * POPUP_ROW + 5, x + 14, y + row * POPUP_ROW + 6, 0xFF000000);
		}
		for (int row = 0; row < rows; row++) {
			guiGraphics.drawString(this.font, popupLabel(this.popupOrder[row]), x + 20,
					y + row * POPUP_ROW + 5, ARGB_WHITE, true);
		}
	}

	/** 菜单里每个状态的小色块。 */
	private static int popupColor(int state) {
		return switch (state) {
			case CustomPhaseJunction.LIGHT_GREEN -> ARGB_GREEN;
			case CustomPhaseJunction.LIGHT_RED -> ARGB_RED;
			case CustomPhaseJunction.LIGHT_FLASH -> ARGB_AMBER;
			default -> ARGB_GRAY;
		};
	}

	/** 菜单里的文字：绿 / 红 / 闪 / 关（“关”不是“灭”）。 */
	private static String popupLabel(int state) {
		return switch (state) {
			case CustomPhaseJunction.LIGHT_GREEN -> "绿";
			case CustomPhaseJunction.LIGHT_RED -> "红";
			case CustomPhaseJunction.LIGHT_FLASH -> "闪";
			default -> "关";
		};
	}

	/** 点到哪个灯像素：先按格子命中，点偏一点就取最近的一盏。 */
	private LightMark lightAt(double mouseX, double mouseY) {
		LightMark nearest = null;
		double bestDistance = 36.0D;
		for (LightMark light : this.lights.values()) {
			final double left = Math.min(this.projectX(light.x()), this.projectX(light.x() + 1));
			final double right = Math.max(this.projectX(light.x()), this.projectX(light.x() + 1));
			final double top = Math.min(this.projectY(light.z()), this.projectY(light.z() + 1));
			final double bottom = Math.max(this.projectY(light.z()), this.projectY(light.z() + 1));
			if (mouseX >= left - 1.0D && mouseX <= right + 1.0D && mouseY >= top - 1.0D && mouseY <= bottom + 1.0D) {
				return light;
			}
			final double dx = this.projectX(light.x() + 0.5D) - mouseX;
			final double dy = this.projectY(light.z() + 0.5D) - mouseY;
			final double distance = dx * dx + dy * dy;
			if (distance < bestDistance) {
				bestDistance = distance;
				nearest = light;
			}
		}
		return nearest;
	}

	// ---------------------------------------------------------------- 鼠标 / 键盘

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (this.popupVisible) {
			final boolean inside = mouseX >= this.popupX && mouseX <= this.popupX + POPUP_WIDTH
					&& mouseY >= this.popupY && mouseY <= this.popupY + POPUP_ROW * this.popupRows;
			if (inside && button == 0) {
				this.applyPopupOption((int) ((mouseY - this.popupY) / POPUP_ROW));
			} else {
				this.closePopup();
			}
			return true;
		}
		if (button == 1 && this.overSearchField(mouseX, mouseY)) {
			this.searchField.setValue("");
			return true;
		}
		if (button == 0 && this.handleListClick(mouseX, mouseY)) {
			return true;
		}
		if (button == 0 && this.insideMap(mouseX, mouseY)) {
			if (this.mode == Mode.DRAW_JUNCTION || this.mode == Mode.DRAW_AVOID
					|| this.mode == Mode.EDIT_AVOID) {
				this.draggingRect = true;
				this.dragStartX = this.worldX(mouseX);
				this.dragStartZ = this.worldZ(mouseY);
				this.dragEndX = this.dragStartX;
				this.dragEndZ = this.dragStartZ;
				this.updateDraftRect();
				return true;
			}
			if (isPhaseEditing()) {
				// 先记下按下的灯；松开时没移动才算点灯，移动了就是拖动地图
				this.pressInMap = true;
				this.pressDragged = false;
				this.pressX = mouseX;
				this.pressY = mouseY;
				this.pressLight = this.lightAt(mouseX, mouseY);
			} else {
				this.panning = true;
			}
		}
		return super.mouseClicked(mouseX, mouseY, button);
	}

	@Override
	public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
		if (this.draggingRect && (this.mode == Mode.DRAW_JUNCTION || this.mode == Mode.DRAW_AVOID
				|| this.mode == Mode.EDIT_AVOID)) {
			this.dragEndX = this.worldX(Math.max(PANEL, Math.min(this.width - 1, mouseX)));
			this.dragEndZ = this.worldZ(Math.max(0, Math.min(this.height - 1, mouseY)));
			this.updateDraftRect();
			return true;
		}
		if (this.pressInMap && (Math.abs(mouseX - this.pressX) > 3.0D || Math.abs(mouseY - this.pressY) > 3.0D)) {
			this.pressDragged = true;
		}
		if ((this.panning || this.pressInMap && this.pressDragged) && this.mode != Mode.DRAW_JUNCTION
				&& this.mode != Mode.DRAW_AVOID && this.mode != Mode.EDIT_AVOID) {
			final double scale = Math.max(SCALE_LOWER_LIMIT, this.scale);
			this.centerX -= dragX / scale;
			this.centerZ -= dragY / scale;
		}
		return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
	}

	@Override
	public boolean mouseReleased(double mouseX, double mouseY, int button) {
		if (this.draggingRect) {
			this.draggingRect = false;
			// 编辑避让区间时只是在图上点了一下（没拖动）：把框恢复成进来时的样子，别缩成 1 格
			if (this.mode == Mode.EDIT_AVOID && this.avoidDraft != null
					&& this.dragStartX == this.dragEndX && this.dragStartZ == this.dragEndZ) {
				this.avoidDraft.setRect(this.avoidEditFromX, this.avoidEditFromZ, this.avoidEditToX,
						this.avoidEditToZ);
			}
			return true;
		}
		final boolean pressed = this.pressInMap;
		final boolean moved = this.pressDragged;
		final LightMark light = this.pressLight;
		this.pressInMap = false;
		this.pressDragged = false;
		this.pressLight = null;
		this.panning = false;
		final boolean handled = super.mouseReleased(mouseX, mouseY, button);
		if (pressed && !moved && light != null) {
			this.openPopup(light, mouseX, mouseY);
		}
		return handled || pressed;
	}

	// 1.20.1 的 Screen#mouseScrolled 只有 (x, y, amount) 三个参数，没有横向滚动量
	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double verticalAmount) {
		if (this.insideList(mouseX, mouseY)) {
			this.setPage(this.page + (int) Math.signum(-verticalAmount));
			return true;
		}
		if (this.insideMap(mouseX, mouseY)) {
			// 完全照 MTR 的缩放公式：先按旧比例把光标下的点挪到中心，再缩放，再按新比例挪回去
			final double oldScale = Math.max(SCALE_LOWER_LIMIT, this.scale);
			final double offsetX = mouseX - PANEL - this.mapWidth() / 2.0D;
			final double offsetZ = mouseY - this.height / 2.0D;
			if (oldScale > SCALE_LOWER_LIMIT && verticalAmount < 0.0D) {
				this.centerX -= offsetX / oldScale;
				this.centerZ -= offsetZ / oldScale;
			}
			final double newScale = Math.min(SCALE_UPPER_LIMIT,
					Math.max(SCALE_LOWER_LIMIT, oldScale * Math.pow(2.0D, verticalAmount)));
			if (oldScale < SCALE_UPPER_LIMIT && verticalAmount > 0.0D) {
				this.centerX += offsetX / newScale;
				this.centerZ += offsetZ / newScale;
			}
			this.scale = newScale;
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, verticalAmount);
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if (keyCode == 256 && this.popupVisible) {
			this.closePopup();
			return true;
		}
		if (keyCode == 256) {
			switch (this.mode) {
				case EDIT_PHASE -> {
					this.commitPhase();
					return true;
				}
				case CREATE_PHASE -> {
					this.phaseDraft = null;
					this.phaseIndex = -1;
					this.lights.clear();
					this.mode = Mode.PHASES;
					this.layout();
					return true;
				}
				case DRAW_JUNCTION -> {
					this.onCancel();
					return true;
				}
				case DRAW_AVOID, EDIT_AVOID -> {
					this.onCancel();
					return true;
				}
				case PHASES -> {
					this.applyAndExit();
					return true;
				}
				case AVOID_ZONES -> {
					// 避让界面按 ESC 直接关掉整个界面，不回相位页
					this.onClose();
					return true;
				}
				default -> {
					this.onClose();
					return true;
				}
			}
		}
		return super.keyPressed(keyCode, scanCode, modifiers);
	}

	@Override
	public void onClose() {
		this.terrain.dispose();
		super.onClose();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	/** 整屏都是自绘的，不需要原版的模糊/泥土背景。 */
	@Override
	public void renderBackground(GuiGraphics guiGraphics) {
	}

	@Override
	public void tick() {
		final Level level = Minecraft.getInstance().level;
		final LocalPlayer player = Minecraft.getInstance().player;
		if (level != null && player != null) {
			// 只把当前视野里的瓦片重画一遍：视野外的瓦片看不到，没必要每 2 秒重算几百个区块
			final double halfWidth = Math.max(0.5D, this.mapWidth() / 2.0D / this.scale);
			final double halfHeight = Math.max(0.5D, this.height / 2.0D / this.scale);
			this.terrain.tick(level, player, 1.0F, this.centerX - halfWidth - 16.0D,
					this.centerZ - halfHeight - 16.0D, this.centerX + halfWidth + 16.0D,
					this.centerZ + halfHeight + 16.0D);
		}
		this.refreshList();
		// 相位页拖动地图跨过区块：按新中心补扫一次，大路口也得能点到远处的灯
		if (isPhaseEditing() && this.selected != null) {
			final int chunkX = ((int) Math.floor(this.centerX)) >> 4;
			final int chunkZ = ((int) Math.floor(this.centerZ)) >> 4;
			if (chunkX != this.lightsChunkX || chunkZ != this.lightsChunkZ) {
				this.scanLights(this.selected);
			}
		}
	}

	// ---------------------------------------------------------------- 视图 / 投影

	private int mapWidth() {
		return Math.max(1, this.width - PANEL);
	}

	/** 以光标（或给定点）为不动点缩放：先把点换成世界坐标，缩放后按新比例把它挪回原位。 */
	private void zoom(double direction, double pivotX, double pivotY) {
		final double worldX = this.worldX(pivotX);
		final double worldZ = this.worldZ(pivotY);
		this.scale = Math.min(SCALE_UPPER_LIMIT, Math.max(SCALE_LOWER_LIMIT,
				this.scale * Math.pow(2.0D, direction)));
		this.centerX = worldX - (pivotX - PANEL - this.mapWidth() / 2.0D) / this.scale;
		this.centerZ = worldZ - (pivotY - this.height / 2.0D) / this.scale;
	}

	/** 只把地图中心挪到指定方块，不动缩放。 */
	private void centerOn(double worldX, double worldZ) {
		this.centerX = worldX;
		this.centerZ = worldZ;
	}

	private double projectX(double worldX) {
		return PANEL + this.mapWidth() / 2.0D + (worldX - this.centerX) * this.scale;
	}

	private double projectY(double worldZ) {
		return this.height / 2.0D + (worldZ - this.centerZ) * this.scale;
	}

	private int worldX(double mouseX) {
		return (int) Math.floor((mouseX - PANEL - this.mapWidth() / 2.0D) / this.scale + this.centerX);
	}

	private int worldZ(double mouseY) {
		return (int) Math.floor((mouseY - this.height / 2.0D) / this.scale + this.centerZ);
	}

	private boolean insideMap(double mouseX, double mouseY) {
		return mouseX >= PANEL && mouseX < this.width && mouseY >= 0 && mouseY < this.height;
	}

	private boolean insideList(double mouseX, double mouseY) {
		return mouseX >= 0 && mouseX < PANEL && mouseY >= LIST_Y && mouseY < this.listHeight();
	}

	private boolean overSearchField(double mouseX, double mouseY) {
		return this.searchField != null && this.searchField.visible && mouseX >= this.searchField.getX()
				&& mouseX < this.searchField.getX() + this.searchField.getWidth()
				&& mouseY >= this.searchField.getY() && mouseY < this.searchField.getY() + this.searchField.getHeight();
	}

	private void updateDraftRect() {
		if (this.draft != null) {
			this.draft.setRect(this.dragStartX, this.dragStartZ, this.dragEndX, this.dragEndZ);
			this.hasRect = true;
		} else if (this.avoidDraft != null) {
			this.avoidDraft.setRect(this.dragStartX, this.dragStartZ, this.dragEndX, this.dragEndZ);
			this.hasRect = true;
		}
		// 拖出框之后「完成」才亮起来
		this.buttonDone.active = !(this.mode == Mode.DRAW_JUNCTION || this.mode == Mode.DRAW_AVOID)
				|| this.hasRect;
	}
}
