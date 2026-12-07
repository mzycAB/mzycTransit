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

	private static final int SCAN_HALF = 128;
	private static final int NEARBY_HALF = 48;

	private static final double SCALE_LOWER_LIMIT = 0.0078125D;
	private static final double SCALE_UPPER_LIMIT = 64.0D;

	private static final boolean MTR_LOADED = FabricLoader.getInstance().isModLoaded("mtr");
	/**
	 * MTR 4.x 才有的核心包（{@code org.mtr.core.*}）。1.20.1 上还可能装 MTR 3.2.2，
	 * 那一版没有这个包，{@link MtrMapOverlay} 里的车站/站台数据无从取起，直接不画，
	 * 免得开面板时抛 {@code NoClassDefFoundError}。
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

	private static final ResourceLocation ICON_FIND = icon("icon_find");
	private static final ResourceLocation ICON_FIND_HOVERED = icon("icon_find_highlighted");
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
		EDIT_PHASE
	}

	private record LightMark(int x, int y, int z, Direction facing, TrafficLightPlan.Function function,
			TrafficLightC3Block block, boolean pedestrian) {
	}

	private record Entry(long junctionId, int phaseIndex, String label, int color, boolean junction) {
	}

	private final BlockPos boardPos;
	private Mode mode = Mode.JUNCTIONS;

	private final MapTerrain terrain = new MapTerrain();
	private Button tabJunctions;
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
	private int phaseIndex = -1;
	private int color = DEFAULT_COLOR;
	private boolean hasRect;
	private boolean draggingRect;
	private int dragStartX;
	private int dragStartZ;
	private int dragEndX;
	private int dragEndZ;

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
	private int page;
	private int totalPages = 1;
	private int hoverRow = -1;
	private int seenRevision = -1;

	public CustomPhaseDashboardScreen(BlockPos boardPos) {
		super(Component.literal("自定义相位"));
		this.boardPos = boardPos;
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

		this.tabJunctions = this.addRenderableWidget(Button.builder(Component.literal("路口"),
				button -> this.switchTab(Mode.JUNCTIONS)).bounds(0, 0, 48, 20).build());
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
		}

		this.listSignature = Long.MIN_VALUE;
		this.layout();
	}

	/** 只改控件位置与显隐，不重建控件，避免在按钮回调里改列表。 */
	private void layout() {
		final int height = this.height;
		final boolean phaseFields = this.mode == Mode.CREATE_PHASE || this.mode == Mode.EDIT_PHASE;
		final boolean junctionFields = this.mode == Mode.DRAW_JUNCTION;
		final boolean fields = phaseFields || junctionFields;

		this.tabJunctions.active = this.mode != Mode.JUNCTIONS;
		this.buttonAdd.visible = this.mode == Mode.JUNCTIONS || this.mode == Mode.PHASES;
		this.buttonAdd.setMessage(Component.literal(this.mode == Mode.PHASES ? "新建相位" : "新建路口"));
		this.buttonDone.visible = this.mode == Mode.PHASES || fields;
		this.buttonDone.setMessage(Component.literal(phaseFields ? "保存相位" : "完成"));
		this.buttonCancel.visible = junctionFields;
		this.nameField.visible = fields;
		this.secondsField.visible = phaseFields;
		this.buttonColor.visible = fields;

		setBounds(this.tabJunctions, 0, 0, 48, 20);
		if (this.mode == Mode.PHASES) {
			// 和「取消」按钮同一水平位置（height - 42），不要贴着列表底部
			setBounds(this.buttonAdd, 0, height - 42, PANEL, 20);
		} else {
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
		} else if (junctionFields) {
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
		// 1.20.1 的 AbstractWidget 没有 setHeight；界面里所有控件高度都是 20，创建时就已定好
	}

	/** 列表可视高度：和 1.20.4 一样，底部留 92 / 80 / 56 像素。 */
	private int listHeight() {
		final boolean fields = this.mode == Mode.CREATE_PHASE || this.mode == Mode.EDIT_PHASE
				|| this.mode == Mode.DRAW_JUNCTION;
		if (fields) {
			return this.height - 92;
		}
		return this.mode == Mode.PHASES ? this.height - 80 : this.height - 56;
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
		if (this.hasRect && this.draft != null) {
			drawMapRect(guiGraphics, this.draft.minX(), this.draft.minZ(), this.draft.maxX() + 1,
					this.draft.maxZ() + 1, 0x55FFFFFF);
			drawMapOutline(guiGraphics, this.draft.minX(), this.draft.minZ(), this.draft.maxX() + 1,
					this.draft.maxZ() + 1, ARGB_WHITE);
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
			final int screenX = (int) this.projectX(junction.minX());
			final int screenY = (int) this.projectY(junction.minZ());
			if (screenX > PANEL && screenX < this.width - 8 && screenY > 2 && screenY < this.height - 12) {
				guiGraphics.drawString(this.font, junction.name(), screenX + 2, screenY + 2, ARGB_WHITE, true);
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
			this.drawRowIcons(guiGraphics, y + this.hoverRow * ROW_HEIGHT + 24, mouseX, this.hoverRow >= 0
					&& this.entries.get(this.hoverRow).junction());
		}
	}

	/**
	 * 行内图标：和 1.20.4 一样从右往左排 —— 删除 124、编辑 104、（路口才有）重划范围 84、定位 64。
	 *
	 * <p>1.20.4 里这两个图标的回调是对调的（点「重划范围」图标进编辑，点「编辑」图标重划范围），
	 * 这里保持一致，免得用起来和旧版不一样。</p>
	 */
	private void drawRowIcons(GuiGraphics guiGraphics, int top, int mouseX, boolean junction) {
		final int rowTop = top;
		if (junction) {
			drawIcon(guiGraphics, ICON_FIND, ICON_FIND_HOVERED, 64, rowTop, mouseX);
			drawIcon(guiGraphics, ICON_DRAW_AREA, ICON_DRAW_AREA_HOVERED, 84, rowTop, mouseX);
			drawIcon(guiGraphics, ICON_EDIT, ICON_EDIT_HOVERED, 104, rowTop, mouseX);
		} else {
			drawIcon(guiGraphics, ICON_EDIT, ICON_EDIT_HOVERED, 104, rowTop, mouseX);
		}
		drawIcon(guiGraphics, ICON_DELETE, ICON_DELETE_HOVERED, 124, rowTop, mouseX);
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
		if (junction && mouseX >= 64 && mouseX < 84) {
			this.onFind(entry);
		} else if (junction && mouseX >= 84 && mouseX < 104) {
			// 与 1.20.4 一致：这个位置是「重划范围」的图标，但回调走的是编辑
			this.onEdit(entry);
		} else if (mouseX >= 104 && mouseX < 124) {
			if (junction) {
				this.onDrawArea(entry);
			} else {
				this.onEdit(entry);
			}
		} else if (mouseX >= 124) {
			this.onDelete(entry);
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
		} else if (this.selected != null) {
			hash = (hash ^ this.selected.id()) * 1099511628211L;
			for (CustomPhaseJunction.Phase phase : this.selected.phases()) {
				hash = (hash ^ phase.name().hashCode()) * 1099511628211L;
				hash = (hash ^ phase.seconds()) * 1099511628211L;
				hash = (hash ^ phase.color()) * 1099511628211L;
			}
		}
		return hash;
	}

	private void refreshList() {
		this.syncSelectedFromServer();
		final String modeKey = this.mode + "|" + this.search;
		final long signature = listSignature();
		if (signature == this.listSignature && modeKey.equals(this.listSignatureMode)) {
			return;
		}
		this.listSignature = signature;
		this.listSignatureMode = modeKey;
		this.entries.clear();
		if (this.mode == Mode.JUNCTIONS || this.mode == Mode.DRAW_JUNCTION) {
			for (CustomPhaseJunction junction : CustomPhaseClientData.junctions()) {
				if (this.search.isEmpty() || junction.name().toLowerCase(Locale.ENGLISH)
						.contains(this.search.toLowerCase(Locale.ENGLISH))) {
					this.entries.add(new Entry(junction.id(), -1, junction.name(), junction.color(), true));
				}
			}
		} else if (this.selected != null) {
			final List<CustomPhaseJunction.Phase> phases = this.selected.phases();
			for (int i = 0; i < phases.size(); i++) {
				final CustomPhaseJunction.Phase phase = phases.get(i);
				if (this.search.isEmpty() || phase.name().toLowerCase(Locale.ENGLISH)
						.contains(this.search.toLowerCase(Locale.ENGLISH))) {
					this.entries.add(new Entry(0L, i, (i + 1) + ". " + phase.name() + " " + phase.seconds() + "s",
							phase.color(), false));
				}
			}
		}
		final int items = this.itemsToShow();
		this.totalPages = this.entries.isEmpty() ? 1 : (int) Math.ceil((double) this.entries.size() / items);
		this.setPage(this.page);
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
		if (this.selected == null || this.phaseDraft != null) {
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

	private void onFind(Entry entry) {
		if (this.mode == Mode.JUNCTIONS) {
			final CustomPhaseJunction junction = findJunction(entry.junctionId());
			if (junction != null) {
				this.centerOn((junction.minX() + junction.maxX()) / 2.0D, (junction.minZ() + junction.maxZ()) / 2.0D);
			}
		}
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
			case PHASES -> this.applyAndExit();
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
		}
	}

	private void switchTab(Mode target) {
		if (target != Mode.JUNCTIONS) {
			return;
		}
		if (this.mode == Mode.PHASES) {
			this.applyAndExit();
		} else if (this.mode == Mode.DRAW_JUNCTION) {
			this.onCancel();
		} else if (this.mode == Mode.CREATE_PHASE || this.mode == Mode.EDIT_PHASE) {
			this.phaseDraft = null;
			this.phaseIndex = -1;
			this.lights.clear();
			this.mode = Mode.PHASES;
			this.layout();
		}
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
		if (this.selected != null) {
			CustomPhaseClientData.sendUpdate(this.selected.copy());
		}
		this.selected = null;
		this.phaseDraft = null;
		this.phaseIndex = -1;
		this.lights.clear();
		this.mode = Mode.JUNCTIONS;
		this.layout();
	}

	private boolean isPhaseEditing() {
		return this.mode == Mode.CREATE_PHASE || this.mode == Mode.EDIT_PHASE;
	}

	private void openColor() {
		if (!isPhaseEditing() && this.mode != Mode.DRAW_JUNCTION) {
			return;
		}
		Minecraft.getInstance().setScreen(new PhaseColorScreen(this, this.color, picked -> {
			this.color = picked;
			if (this.phaseDraft != null) {
				this.phaseDraft.setColor(picked);
			} else if (this.draft != null) {
				this.draft.setColor(picked);
			}
		}));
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
			return switch (state) {
				case CustomPhaseJunction.LIGHT_GREEN -> ARGB_GREEN;
				case CustomPhaseJunction.LIGHT_RED -> ARGB_RED;
				default -> ARGB_GRAY;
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
		double centerX = (this.projectX(light.x()) + this.projectX(light.x() + 1)) / 2.0D;
		double centerY = (this.projectY(light.z()) + this.projectY(light.z() + 1)) / 2.0D;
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
			this.drawPersonIcon(guiGraphics, centerX, centerY, size);
		} else {
			this.drawFunctionArrow(guiGraphics, light, centerX, centerY, size);
		}
	}

	/**
	 * 人行灯像素里的图标：一个行走的人形（就是绿灯灯面上的那个绿人）。
	 * 红灯、绿灯像素画的是同一个人形，只靠像素底色区分红绿。
	 */
	private void drawPersonIcon(GuiGraphics guiGraphics, double centerX, double centerY, double size) {
		final double head = Math.max(2.0D, Math.round(size * 0.15D));
		final double headY = centerY - size * 0.33D;
		fill(guiGraphics, centerX - head / 2.0D, headY, centerX + head / 2.0D, headY + head, ARGB_WHITE);
		final double thickness = Math.max(1.0D, Math.round(size * 0.045D));
		personStroke(guiGraphics, centerX, centerY - size * 0.19D, centerX, centerY + size * 0.02D, thickness);
		personStroke(guiGraphics, centerX + size * 0.03D, centerY - size * 0.16D, centerX + size * 0.13D,
				centerY + size * 0.01D, thickness);
		personStroke(guiGraphics, centerX - size * 0.03D, centerY - size * 0.16D, centerX - size * 0.17D,
				centerY - size * 0.05D, thickness);
		personStroke(guiGraphics, centerX + size * 0.02D, centerY + size * 0.02D, centerX + size * 0.12D,
				centerY + size * 0.32D, thickness);
		personStroke(guiGraphics, centerX - size * 0.02D, centerY + size * 0.02D, centerX - size * 0.16D,
				centerY + size * 0.20D, thickness);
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
			if (block instanceof TrafficLightR2PlanBlock pedestrian) {
				greenRemaining = pedestrian.greenRemaining(gameTime);
			} else if (block instanceof TrafficLightPlanBlock plan && display.isGreenFamily()) {
				greenRemaining = TrafficLightPlan.greenRemaining(plan.preset(), plan.axis(), plan.function(),
						gameTime);
			}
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
		// 人行灯没有黄闪，菜单只有绿 / 红 / 关三行
		this.popupRows = light.pedestrian() ? 3 : POPUP_ROWS;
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
		final int state = light.pedestrian() ? switch (row) {
			case 0 -> CustomPhaseJunction.LIGHT_GREEN;
			case 1 -> CustomPhaseJunction.LIGHT_RED;
			case 2 -> CustomPhaseJunction.LIGHT_OFF;
			default -> -1;
		} : switch (row) {
			case 0 -> CustomPhaseJunction.LIGHT_GREEN;
			case 1 -> CustomPhaseJunction.LIGHT_RED;
			case 2 -> CustomPhaseJunction.LIGHT_OFF;
			case 3 -> CustomPhaseJunction.LIGHT_FLASH;
			default -> -1;
		};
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
		final int[] colors = { ARGB_GREEN, ARGB_RED, ARGB_GRAY, ARGB_AMBER };
		for (int row = 0; row < rows; row++) {
			guiGraphics.fill(x + 6, y + row * POPUP_ROW + 5, x + 14, y + row * POPUP_ROW + 13, colors[row]);
			guiGraphics.fill(x + 6, y + row * POPUP_ROW + 5, x + 14, y + row * POPUP_ROW + 6, 0xFF000000);
		}
		final String[] labels = { "绿", "红", "关", "闪" };
		for (int row = 0; row < rows; row++) {
			guiGraphics.drawString(this.font, labels[row], x + 20, y + row * POPUP_ROW + 5, ARGB_WHITE, true);
		}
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
			if (this.mode == Mode.DRAW_JUNCTION) {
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
		if (this.draggingRect && this.mode == Mode.DRAW_JUNCTION) {
			this.dragEndX = this.worldX(Math.max(PANEL, Math.min(this.width - 1, mouseX)));
			this.dragEndZ = this.worldZ(Math.max(0, Math.min(this.height - 1, mouseY)));
			this.updateDraftRect();
			return true;
		}
		if (this.pressInMap && (Math.abs(mouseX - this.pressX) > 3.0D || Math.abs(mouseY - this.pressY) > 3.0D)) {
			this.pressDragged = true;
		}
		if ((this.panning || this.pressInMap && this.pressDragged) && this.mode != Mode.DRAW_JUNCTION) {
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
				case PHASES -> {
					this.applyAndExit();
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
		}
	}
}
