package com.mzycab.mzyctransit.client;

import com.mzycab.mzyctransit.block.Display;
import com.mzycab.mzyctransit.block.GreenFlash;
import com.mzycab.mzyctransit.block.TrafficLightC3Block;
import com.mzycab.mzyctransit.block.TrafficLightPlan;
import com.mzycab.mzyctransit.block.TrafficLightPlanBlock;
import com.mzycab.mzyctransit.block.TrafficLightR2PlanBlock;
import com.mzycab.mzyctransit.MzycTransit;
import com.mzycab.mzyctransit.traffic.CustomPhaseJunction;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.mtr.core.data.TransportMode;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.mapping.holder.ClickableWidget;
import org.mtr.mapping.holder.Text;
import org.mtr.mapping.mapper.ButtonWidgetExtension;
import org.mtr.mapping.mapper.GraphicsHolder;
import org.mtr.mapping.mapper.GuiDrawing;
import org.mtr.mapping.mapper.ScreenExtension;
import org.mtr.mapping.mapper.TextFieldWidgetExtension;
import org.mtr.mapping.mapper.TextHelper;
import org.mtr.mapping.tool.TextCase;
import org.mtr.mod.client.IDrawing;
import org.mtr.mod.screen.DashboardList;
import org.mtr.mod.screen.DashboardListItem;
import org.mtr.mod.screen.DeleteConfirmationScreen;
import org.mtr.mod.screen.WidgetColorSelector;
import org.mtr.mod.screen.WidgetMap;

import java.lang.reflect.Field;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 自定义相位板界面。
 *
 * <p>界面骨架、地图、列表、颜色选择器全部直接使用 MTR「铁路仪表板」的实现：
 * 左侧 144 像素深色栏 + 右侧 MTR 世界地图（{@link WidgetMap}，拖拽平移、滚轮缩放、
 * 玩家与车站标记都来自 MTR），列表用 {@link DashboardList}（悬浮图标、搜索、翻页），
 * 颜色用 {@link WidgetColorSelector}；布局参照 MTR 的 {@code DashboardScreen}。</p>
 *
 * <p>MTR 以 MIT 协议开源，Copyright (c) 2022 Jonathan Ho。</p>
 */
public class CustomPhaseDashboardScreen extends ScreenExtension {
	private static final int PANEL = 144;
	private static final int ARGB_PANEL = 0xFF121212;
	private static final int ARGB_WHITE = 0xFFFFFFFF;
	/** 相位编辑里的四态：黄闪（闪）/ 绿 / 红 / 关。灰是“关”，比之前亮一点。 */
	private static final int ARGB_GREEN = 0xFF35D04A;
	private static final int ARGB_RED = 0xFFE23A3A;
	private static final int ARGB_AMBER = 0xFFFFC21E;
	/** 关：亮一点的灰，像素照样带白框和双线框，只是颜色变了。 */
	private static final int ARGB_GRAY = 0xFFBFBFBF;
	private static final int DEFAULT_COLOR = 0x808080;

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
			int preset, TrafficLightC3Block block, boolean pedestrian) {
	}

	private final BlockPos boardPos;
	private Mode mode = Mode.JUNCTIONS;

	private final WidgetMap widgetMap;
	private final DashboardList dashboardList;
	private final ButtonWidgetExtension tabJunctions;
	private final ButtonWidgetExtension buttonAdd;
	private final ButtonWidgetExtension buttonDone;
	private final ButtonWidgetExtension buttonCancel;
	private final ButtonWidgetExtension buttonZoomIn;
	private final ButtonWidgetExtension buttonZoomOut;
	private final TextFieldWidgetExtension nameField;
	private final TextFieldWidgetExtension secondsField;
	private final WidgetColorSelector colorSelector;

	private String search = "";
	private CustomPhaseJunction draft;
	private boolean draftExisting;
	private CustomPhaseJunction selected;
	private CustomPhaseJunction.Phase phaseDraft;
	private int phaseIndex = -1;
	private boolean hasRect;
	private boolean dragging;
	private int dragStartX;
	private int dragStartZ;
	private int dragEndX;
	private int dragEndZ;
	/** 相位页在地图上按下：松开时如果没拖动就算点灯。 */
	private boolean pressInMap;
	private boolean pressDragged;
	private double pressX;
	private double pressY;
	private LightMark pressLight;
	/** 灯位上的右键式小菜单：绿 / 红 / 关（人行灯）/ 闪（车道灯）。 */
	private boolean popupVisible;
	private double popupX;
	private double popupY;
	private LightMark popupLight;
	/** 当前这个小菜单有几行：车道灯 4 行（含“闪”），人行灯 3 行（没有“闪”）。 */
	private int popupRows = 4;
	private static final int POPUP_WIDTH = 62;
	private static final int POPUP_ROW = 18;
	private static final int POPUP_ROWS = 4;
	/** 每帧缓存一次的视图参数：每个灯位都要做十几次世界→屏幕换算，逐次反射取值太贵。 */
	private double frameScale = 1.0;
	private double frameCenterX;
	private double frameCenterZ;
	/** 扫描灯位时以地图中心为准的半径（格）：路口再大，也只扫眼前这一片，不随路口面积变慢。 */
	private static final int SCAN_HALF = 128;
	/** 玩家附近（没划进路口也算）的参照灯扫描半径。 */
	private static final int NEARBY_HALF = 48;
	private final Map<Long, LightMark> lights = new LinkedHashMap<>();
	private final Map<Long, LightMark> allLights = new LinkedHashMap<>();
	private long allLightsSignature = Long.MIN_VALUE;
	/** 列表最后一次重建时的内容摘要；摘要没变就不重建。 */
	private long listSignature = Long.MIN_VALUE;
	/** 相位页的灯表是按地图中心哪个区块扫的：平移跨区块就重扫这一片。 */
	private int lightsChunkX = Integer.MIN_VALUE;
	private int lightsChunkZ = Integer.MIN_VALUE;
	/** 反射读不到 MTR 私有字段时的兜底投影参数（我们自己记一份）。 */
	private double trackedCenterX;
	private double trackedCenterZ;
	private double trackedScale = 1.0;
	/**
	 * 视图锁：只有玩家自己拖动、滚轮、± 按钮能改地图的缩放与中心；
	 * 换页、点编辑、开相位等任何程序动作都还原回锁定的视图。
	 */
	private boolean viewLocked;
	private double viewScale = 1.0;
	private double viewCenterX;
	private double viewCenterZ;

	private static Field fieldCenterX;
	private static Field fieldCenterY;
	private static Field fieldScale;

	static {
		try {
			fieldCenterX = WidgetMap.class.getDeclaredField("centerX");
			fieldCenterY = WidgetMap.class.getDeclaredField("centerY");
			fieldScale = WidgetMap.class.getDeclaredField("scale");
			fieldCenterX.setAccessible(true);
			fieldCenterY.setAccessible(true);
			fieldScale.setAccessible(true);
		} catch (Exception ignored) {
			fieldCenterX = null;
			fieldCenterY = null;
			fieldScale = null;
		}
	}

	public CustomPhaseDashboardScreen(BlockPos boardPos) {
		super("自定义相位");
		this.boardPos = boardPos;

		this.widgetMap = new WidgetMap(TransportMode.TRAIN, (corner1, corner2) -> {
		}, () -> {
		}, platformId -> {
		}, savedRail -> {
		}, (mouseX, mouseY) -> false);
		this.widgetMap.setShowStations(true);
		final LocalPlayer localPlayer = Minecraft.getInstance().player;
		if (localPlayer != null) {
			this.trackedCenterX = localPlayer.getX();
			this.trackedCenterZ = localPlayer.getZ();
		}

		this.tabJunctions = new ButtonWidgetExtension(0, 0, 0, 20,
				TextHelper.literal("路口"), button -> this.switchTab(Mode.JUNCTIONS));
		this.buttonAdd = new ButtonWidgetExtension(0, 0, 0, 20,
				TextHelper.literal("新建路口"), button -> this.onAdd());
		this.buttonDone = new ButtonWidgetExtension(0, 0, 0, 20,
				TextHelper.literal("完成"), button -> this.onDone());
		this.buttonCancel = new ButtonWidgetExtension(0, 0, 0, 20,
				TextHelper.literal("取消"), button -> this.onCancel());
		this.buttonZoomIn = new ButtonWidgetExtension(0, 0, 0, 20,
				TextHelper.literal("+"), button -> this.widgetMap.scale(1.0));
		this.buttonZoomOut = new ButtonWidgetExtension(0, 0, 0, 20,
				TextHelper.literal("-"), button -> this.widgetMap.scale(-1.0));

		this.nameField = new TextFieldWidgetExtension(0, 0, 0, 20, 24,
				TextCase.DEFAULT, null, "名字");
		this.secondsField = new TextFieldWidgetExtension(0, 0, 0, 20, 4,
				TextCase.DEFAULT, "\\D", "秒");
		this.colorSelector = new WidgetColorSelector(this, true, this::onColorPicked);
		this.colorSelector.setColor(DEFAULT_COLOR);

		this.nameField.setChangedListener2(text -> {
			if (this.phaseDraft != null) {
				this.phaseDraft.setName(text);
			} else if (this.draft != null) {
				this.draft.setName(text);
			}
		});
		this.secondsField.setChangedListener2(text -> {
			if (this.phaseDraft != null && !text.isEmpty()) {
				try {
					this.phaseDraft.setSeconds(Integer.parseInt(text));
				} catch (NumberFormatException ignored) {
				}
			}
		});

		// 列表图标位置与 MTR 的回调含义相反，这里按实际显示位置对调：
		// 2 号图标 = 编辑，3 号图标 = 重划范围（相位页只有编辑图标，落在 3 号位上，所以它也要能进编辑）
		this.dashboardList = new DashboardList(this::onFind, this::onRowEditIcon, this::onRowAreaIcon, null, null,
				this::onDelete, null, () -> this.search, text -> this.search = text);
	}

	/** 2 号图标：路口页进相位列表，相位页进相位编辑。 */
	private void onRowEditIcon(DashboardListItem item, int index) {
		onEdit(item, index);
	}

	/** 3 号图标：路口页重划范围；相位页没有重划，仍然是编辑相位。 */
	private void onRowAreaIcon(DashboardListItem item, int index) {
		if (this.mode == Mode.JUNCTIONS) {
			onDrawArea(item, index);
		} else {
			onEdit(item, index);
		}
	}

	@Override
	public boolean isPauseScreen2() {
		return false;
	}

	@Override
	protected void init2() {
		super.init2();
		final int width = this.width;
		final int height = this.height;
		final int bottomRow = height - 20;

		this.widgetMap.setPositionAndSize(PANEL, 0, Math.max(1, width - PANEL), height);
		IDrawing.setPositionAndWidth(this.tabJunctions, 0, 0, 48);
		IDrawing.setPositionAndWidth(this.buttonAdd, 0, bottomRow, PANEL);
		IDrawing.setPositionAndWidth(this.buttonDone, 0, bottomRow, PANEL);
		IDrawing.setPositionAndWidth(this.buttonCancel, 0, bottomRow - 22, PANEL);
		IDrawing.setPositionAndWidth(this.buttonZoomIn, width - 40, bottomRow - 20, 20);
		IDrawing.setPositionAndWidth(this.buttonZoomOut, width - 20, bottomRow - 20, 20);
		IDrawing.setPositionAndWidth(this.nameField, 2, height - 64, 140);
		IDrawing.setPositionAndWidth(this.secondsField, 2, height - 42, 44);
		IDrawing.setPositionAndWidth(this.colorSelector, 50, height - 42, 44);

		this.dashboardList.x = 0;
		this.dashboardList.y = 20;
		this.dashboardList.width = PANEL;
		// 重开界面（含窗口缩放）时列表要重建一次，不能靠摘要跳过
		this.listSignature = Long.MIN_VALUE;
		this.layout();

		this.dashboardList.init(this::addChild);
		this.addChild(new ClickableWidget(this.tabJunctions));
		this.addChild(new ClickableWidget(this.buttonAdd));
		this.addChild(new ClickableWidget(this.buttonDone));
		this.addChild(new ClickableWidget(this.buttonCancel));
		this.addChild(new ClickableWidget(this.buttonZoomIn));
		this.addChild(new ClickableWidget(this.buttonZoomOut));
		this.addChild(new ClickableWidget(this.nameField));
		this.addChild(new ClickableWidget(this.secondsField));
		this.addChild(new ClickableWidget(this.colorSelector));
		this.addSelectableChild(new ClickableWidget(this.widgetMap));
		this.refreshViewCache();
	}

	/**
	 * 只把地图中心挪到指定方块，不动缩放（旧版就是这么做的，缩放手感正常）。
	 */
	private void centerOn(double worldX, double worldZ) {
		writeView(mapScale(), worldX, worldZ);
		captureView();
	}

	/** 把地图的缩放与中心直接写进 MTR 的 WidgetMap（反射，失败就只记兜底值）。 */
	private void writeView(double scale, double centerX, double centerZ) {
		this.trackedScale = scale;
		this.trackedCenterX = centerX;
		this.trackedCenterZ = centerZ;
		try {
			if (fieldScale != null) {
				fieldScale.setDouble(this.widgetMap, scale);
			}
			if (fieldCenterX != null) {
				fieldCenterX.setDouble(this.widgetMap, centerX);
			}
			if (fieldCenterY != null) {
				fieldCenterY.setDouble(this.widgetMap, centerZ);
			}
		} catch (Exception ignored) {
		}
	}

	/** 玩家自己动了地图之后调用：把当前视图记为新的锁定值。 */
	private void captureView() {
		this.viewLocked = true;
		this.viewScale = mapScale();
		this.viewCenterX = mapCenterX();
		this.viewCenterZ = mapCenterZ();
		this.frameScale = this.viewScale;
		this.frameCenterX = this.viewCenterX;
		this.frameCenterZ = this.viewCenterZ;
	}

	/** 把这一帧的缩放/中心读一次缓存起来，下面的投影全部用缓存值。 */
	private void refreshViewCache() {
		this.frameScale = mapScale();
		this.frameCenterX = mapCenterX();
		this.frameCenterZ = mapCenterZ();
	}

	/** 每帧渲染前校验：缩放/中心被程序改了就按锁定值还原。 */
	private void enforceView() {
		if (!this.viewLocked) {
			captureView();
			return;
		}
		final double scale = mapScale();
		final double centerX = mapCenterX();
		final double centerZ = mapCenterZ();
		if (Math.abs(scale - this.viewScale) > 1.0E-6
				|| Math.abs(centerX - this.viewCenterX) > 1.0E-4
				|| Math.abs(centerZ - this.viewCenterZ) > 1.0E-4) {
			writeView(this.viewScale, this.viewCenterX, this.viewCenterZ);
		}
	}

	/** 只改控件位置与显隐，不重建 children，避免在按钮回调里改列表。 */
	private void layout() {
		final int height = this.height;
		final boolean phaseFields = this.mode == Mode.CREATE_PHASE || this.mode == Mode.EDIT_PHASE;
		final boolean junctionFields = this.mode == Mode.DRAW_JUNCTION;
		final boolean fields = phaseFields || junctionFields;

		this.tabJunctions.active = this.mode != Mode.JUNCTIONS;
		this.buttonAdd.visible = this.mode == Mode.JUNCTIONS || this.mode == Mode.PHASES;
		this.buttonAdd.setMessage2(Text.of(this.mode == Mode.PHASES ? "新建相位" : "新建路口"));
		this.buttonDone.visible = this.mode == Mode.PHASES || fields;
		this.buttonDone.setMessage2(Text.of(phaseFields ? "保存相位" : "完成"));
		this.buttonCancel.visible = junctionFields;
		this.nameField.visible = fields;
		this.secondsField.visible = phaseFields;
		this.colorSelector.visible = fields;

		if (this.mode == Mode.PHASES) {
			// 和「取消」按钮同一水平位置（height - 42），不要贴着列表底部
			IDrawing.setPositionAndWidth(this.buttonAdd, 0, height - 42, PANEL);
		} else {
			IDrawing.setPositionAndWidth(this.buttonAdd, 0, height - 20, PANEL);
		}
		if (phaseFields) {
			// 名字与秒数同一行：秒数贴在名字右侧，名字缩短让位；颜色在下一行
			IDrawing.setPositionAndWidth(this.nameField, 2, height - 64, 92);
			IDrawing.setPositionAndWidth(this.secondsField, 96, height - 64, 44);
			this.colorSelector.setX2(2);
			this.colorSelector.setY2(height - 42);
			this.colorSelector.setWidth2(44);
		} else if (junctionFields) {
			IDrawing.setPositionAndWidth(this.nameField, 2, height - 64, 92);
			this.colorSelector.setX2(98);
			this.colorSelector.setY2(height - 64);
			this.colorSelector.setWidth2(44);
		}

		this.dashboardList.height = height - (fields ? 92 : this.mode == Mode.PHASES ? 80 : 56);
		this.refreshList();
	}

	// ---------------------------------------------------------------- 渲染

	@Override
	public void render(GraphicsHolder graphicsHolder, int mouseX, int mouseY, float delta) {
		this.enforceView();
		this.refreshViewCache();
		this.widgetMap.render(graphicsHolder, mouseX, mouseY, delta);
		graphicsHolder.push();
		graphicsHolder.translate(0.0, 0.0, 500.0);

		final GuiDrawing drawing = new GuiDrawing(graphicsHolder);
		drawing.beginDrawingRectangle();
		drawing.drawRectangle(0.0, 0.0, PANEL, this.height, ARGB_PANEL);
		drawing.finishDrawingRectangle();

		this.drawOverlays(graphicsHolder, drawing, mouseX, mouseY);
		if (this.popupVisible && (this.mode == Mode.CREATE_PHASE || this.mode == Mode.EDIT_PHASE)) {
			this.drawPopup(drawing, graphicsHolder);
		}
		this.dashboardList.render(graphicsHolder);

		super.render(graphicsHolder, mouseX, mouseY, delta);
		graphicsHolder.pop();
	}

	private void drawOverlays(GraphicsHolder graphicsHolder, GuiDrawing drawing, int mouseX, int mouseY) {
		final int maxX = this.width;
		final List<CustomPhaseJunction> junctions = CustomPhaseClientData.junctions();

		drawing.beginDrawingRectangle();
		for (CustomPhaseJunction junction : junctions) {
			drawMapRect(drawing, junction.minX(), junction.minZ(), junction.maxX() + 1, junction.maxZ() + 1,
					0x40000000 | junction.color(), maxX);
			drawMapOutline(drawing, junction.minX(), junction.minZ(), junction.maxX() + 1, junction.maxZ() + 1,
					0xFF000000 | junction.color(), maxX);
		}
		if (this.selected != null) {
			drawMapOutline(drawing, this.selected.minX(), this.selected.minZ(),
					this.selected.maxX() + 1, this.selected.maxZ() + 1, ARGB_WHITE, maxX);
		}
		if (this.hasRect && this.draft != null) {
			drawMapRect(drawing, this.draft.minX(), this.draft.minZ(), this.draft.maxX() + 1,
					this.draft.maxZ() + 1, 0x55FFFFFF, maxX);
			drawMapOutline(drawing, this.draft.minX(), this.draft.minZ(), this.draft.maxX() + 1,
					this.draft.maxZ() + 1, ARGB_WHITE, maxX);
		}
		final boolean phaseEditing = this.mode == Mode.CREATE_PHASE || this.mode == Mode.EDIT_PHASE;
		if (phaseEditing) {
			// 相位页：路口内的灯按本相位四态上色，路口外的灯照实时灯色作参照（都不能改）
			ensureAllLights();
			for (LightMark light : this.allLights.values()) {
				final long key = CustomPhaseJunction.columnKey(light.x(), light.z());
				final boolean controllable = this.lights.containsKey(key);
				final boolean hovered = controllable && !this.popupVisible
						&& this.lightContains(light, mouseX, mouseY);
				final int color = controllable && this.phaseDraft != null
						? phaseColor(this.phaseDraft.stateOf(key), light.pedestrian()) : liveLightColor(light);
				drawLightMarker(drawing, light, color, maxX, hovered);
			}
		} else {
			// 一级界面：所有相位 5 灯头都按真实灯色实时变化（绿/红/黄闪/灰）
			ensureAllLights();
			for (LightMark light : this.allLights.values()) {
				drawLightMarker(drawing, light, liveLightColor(light), maxX, false);
			}
		}
		drawing.finishDrawingRectangle();

		for (CustomPhaseJunction junction : junctions) {
			final int screenX = (int) projectX(junction.minX());
			final int screenY = (int) projectY(junction.minZ());
			if (screenX > PANEL && screenX < maxX - 8 && screenY > 2 && screenY < this.height - 12) {
				graphicsHolder.drawText(junction.name(), screenX + 2, screenY + 2, ARGB_WHITE, true,
						GraphicsHolder.getDefaultLight());
			}
		}

		if (!phaseEditing) {
			graphicsHolder.drawText("灯位 " + this.allLights.size(), this.width - 62, 4, 0xFFBBBBBB, true,
					GraphicsHolder.getDefaultLight());
		}
		if (this.mode == Mode.DRAW_JUNCTION && this.hasRect && this.draft != null) {
			graphicsHolder.drawText(this.draft.name() + " " + this.draft.width() + "×" + this.draft.depth(),
					PANEL + 6, this.height - 32, ARGB_WHITE, true, GraphicsHolder.getDefaultLight());
		}
		if (this.mode == Mode.CREATE_PHASE || this.mode == Mode.EDIT_PHASE) {
			if (this.lights.isEmpty()) {
				graphicsHolder.drawText("本路口范围内没有找到相位 5 的灯头（车道灯或人行灯）", PANEL + 6, this.height - 48,
						0xFFFF8080, true, GraphicsHolder.getDefaultLight());
			}
		}
	}

	private void drawMapRect(GuiDrawing drawing, int worldX1, int worldZ1, int worldX2, int worldZ2,
			int color, int maxX) {
		final double x1 = Math.max(PANEL, projectX(worldX1));
		final double y1 = projectY(worldZ1);
		final double x2 = Math.min(maxX, projectX(worldX2));
		final double y2 = projectY(worldZ2);
		if (x2 <= x1 || y2 < 0 || y1 > this.height) {
			return;
		}
		drawing.drawRectangle(x1, y1, x2, y2, color);
	}

	private void drawMapOutline(GuiDrawing drawing, int worldX1, int worldZ1, int worldX2, int worldZ2,
			int color, int maxX) {
		final double x1 = Math.max(PANEL, projectX(worldX1));
		final double y1 = Math.max(0.0, projectY(worldZ1));
		final double x2 = Math.min(maxX, projectX(worldX2));
		final double y2 = Math.min(this.height, projectY(worldZ2));
		if (x2 <= x1 || y2 <= y1) {
			return;
		}
		drawing.drawRectangle(x1, y1, x2, y1 + 1, color);
		drawing.drawRectangle(x1, y2 - 1, x2, y2, color);
		drawing.drawRectangle(x1, y1, x1 + 1, y2, color);
		drawing.drawRectangle(x2 - 1, y1, x2, y2, color);
	}

	/** 相位编辑里的四态配色；人行灯没有“闪”，未设置（等同不亮）与“关”都画灰。 */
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
	 * 灯位像素：按方块的世界坐标投影画实心方块，尺寸严格跟着地图缩放走（MTR 的车站像素就是这么画的），
	 * 不设最小放大；外面一圈白边（灯罩那一侧是隔开一段的双线），像素够大时在里面画这道灯的方向箭头。
	 */
	private void drawLightMarker(GuiDrawing drawing, LightMark light, int markerColor, int maxX, boolean hovered) {
		final double x1 = projectX(light.x());
		final double z1 = projectY(light.z());
		final double x2 = projectX(light.x() + 1);
		final double z2 = projectY(light.z() + 1);
		double centerX = (projectX(light.x()) + projectX(light.x() + 1)) / 2.0;
		double centerY = (projectY(light.z()) + projectY(light.z() + 1)) / 2.0;
		if (centerX < PANEL - 8 || centerX > maxX + 8 || centerY < -8 || centerY > this.height + 8) {
			return;
		}
		// 和 MTR 画车站像素一样：完全按世界坐标投影，不做最小尺寸放大，
		// 地图缩小时像素跟着一起缩，只保证落笔不小于 1 像素（否则会整块消失）
		double halfWidth = Math.max(0.5, Math.abs(x2 - x1) / 2.0);
		double halfHeight = Math.max(0.5, Math.abs(z2 - z1) / 2.0);
		if (hovered) {
			// 悬浮放大 10%
			halfWidth *= 1.1;
			halfHeight *= 1.1;
		}
		double left = Math.max(PANEL, centerX - halfWidth);
		double right = Math.min(maxX, centerX + halfWidth);
		double top = Math.max(0.0, centerY - halfHeight);
		double bottom = Math.min(this.height, centerY + halfHeight);
		if (right <= left || bottom <= top) {
			return;
		}
		centerX = (left + right) / 2.0;
		centerY = (top + bottom) / 2.0;
		drawing.drawRectangle(left, top, right, bottom, markerColor);

		final double size = Math.min(right - left, bottom - top);
		if (size < 4.0) {
			return;
		}
		// 白边：比上一版细一半（size 的 4%，最少 1 像素）
		final double line = Math.max(1.0, Math.ceil(size * 0.04));
		final double gap = Math.max(1.0, Math.ceil(size * 0.06));
		drawing.drawRectangle(left, top, right, top + line, ARGB_WHITE);
		drawing.drawRectangle(left, bottom - line, right, bottom, ARGB_WHITE);
		drawing.drawRectangle(left, top, left + line, bottom, ARGB_WHITE);
		drawing.drawRectangle(right - line, top, right, bottom, ARGB_WHITE);
		// 灯罩那一侧：两条细线，中间留一条缝
		switch (light.facing()) {
			case NORTH -> {
				drawing.drawRectangle(left, top, right, top + line, ARGB_WHITE);
				final double inner = top + line + gap;
				if (inner + line <= bottom) {
					drawing.drawRectangle(left, inner, right, inner + line, ARGB_WHITE);
				}
			}
			case SOUTH -> {
				drawing.drawRectangle(left, bottom - line, right, bottom, ARGB_WHITE);
				final double inner = bottom - line - gap - line;
				if (inner >= top) {
					drawing.drawRectangle(left, inner, right, inner + line, ARGB_WHITE);
				}
			}
			case WEST -> {
				drawing.drawRectangle(left, top, left + line, bottom, ARGB_WHITE);
				final double inner = left + line + gap;
				if (inner + line <= right) {
					drawing.drawRectangle(inner, top, inner + line, bottom, ARGB_WHITE);
				}
			}
			case EAST -> {
				drawing.drawRectangle(right - line, top, right, bottom, ARGB_WHITE);
				final double inner = right - line - gap - line;
				if (inner >= left) {
					drawing.drawRectangle(inner, top, inner + line, bottom, ARGB_WHITE);
				}
			}
			default -> {
			}
		}
		if (size < 9.0) {
			return;
		}
		if (light.pedestrian()) {
			drawPersonIcon(drawing, centerX, centerY, size);
		} else {
			drawFunctionArrow(drawing, light, centerX, centerY, size);
		}
	}

	/**
	 * 人行灯像素里的图标：一个行走的人形（就是绿灯灯面上的那个绿人）。
	 *
	 * <p>红灯、绿灯像素画的是同一个人形，只靠像素底色区分红绿——人行灯没有左转 / 掉头，
	 * 所以这里不画箭头。人形在屏幕坐标里保持竖直，不随灯的朝旋转。</p>
	 */
	private void drawPersonIcon(GuiDrawing drawing, double centerX, double centerY, double size) {
		// 头：上半部一个方块（小尺寸下画圆会糊，方块最清楚）
		final double head = Math.max(2.0, Math.round(size * 0.15));
		final double headY = centerY - size * 0.33;
		drawing.drawRectangle(centerX - head / 2.0, headY, centerX + head / 2.0, headY + head, ARGB_WHITE);
		final double thickness = Math.max(1.0, Math.round(size * 0.045));
		// 躯干
		personStroke(drawing, centerX, centerY - size * 0.19, centerX, centerY + size * 0.02, thickness);
		// 右臂：贴身子垂下
		personStroke(drawing, centerX + size * 0.03, centerY - size * 0.16,
				centerX + size * 0.13, centerY + size * 0.01, thickness);
		// 左臂：向前抬起 30°（和绿灯绿人一样）
		personStroke(drawing, centerX - size * 0.03, centerY - size * 0.16,
				centerX - size * 0.17, centerY - size * 0.05, thickness);
		// 右腿：落地
		personStroke(drawing, centerX + size * 0.02, centerY + size * 0.02,
				centerX + size * 0.12, centerY + size * 0.32, thickness);
		// 左腿：抬起 30°
		personStroke(drawing, centerX - size * 0.02, centerY + size * 0.02,
				centerX - size * 0.16, centerY + size * 0.20, thickness);
	}

	/** 用一串小方块画一根粗线（屏幕坐标，不旋转）：小尺寸下比斜矩形稳，不会漏像素。 */
	private void personStroke(GuiDrawing drawing, double x1, double y1, double x2, double y2, double thickness) {
		final int steps = Math.max(1, (int) Math.round(Math.max(Math.abs(x2 - x1), Math.abs(y2 - y1))));
		final double half = Math.max(0.5, thickness / 2.0);
		for (int i = 0; i <= steps; i++) {
			final double t = i / (double) steps;
			final double x = x1 + (x2 - x1) * t;
			final double y = y1 + (y2 - y1) * t;
			drawing.drawRectangle(x - half, y - half, x + half, y + half, ARGB_WHITE);
		}
	}

	/**
	 * 像素里的箭头按这道灯的功能画（和灯模特上的箭头一致）：
	 * 直行 = 直箭头，左转 / 右转 = 拐弯箭头，掉头 = U 形箭头；
	 * 方向跟随灯的朝向旋转。方块 FACING 指背向来车的一侧，所以箭头用它的反方向。
	 */
	private void drawFunctionArrow(GuiDrawing drawing, LightMark light, double centerX, double centerY,
			double size) {
		final double fx = light.facing().getStepX();
		final double fz = light.facing().getStepZ();
		if (fx == 0.0 && fz == 0.0) {
			return;
		}
		// forward = 车流方向（与灯朝向相反）；left = 顺着车流看过去的左手边
		final double ux = -fx;
		final double uz = -fz;
		final double lx = uz;
		final double lz = -ux;
		switch (light.function()) {
			case LEFT -> drawTurnArrow(drawing, centerX, centerY, ux, uz, lx, lz, size, 1.0);
			case RIGHT -> drawTurnArrow(drawing, centerX, centerY, ux, uz, lx, lz, size, -1.0);
			case UTURN -> drawUturnArrow(drawing, centerX, centerY, ux, uz, lx, lz, size);
			default -> drawStraightArrow(drawing, centerX, centerY, ux, uz, size);
		}
	}

	private void drawStraightArrow(GuiDrawing drawing, double cx, double cy, double ux, double uz,
			double size) {
		final double shaft = Math.max(1.0, Math.round(size * 0.05));
		cellBar(drawing, cx, cy, ux, uz, -size * 0.32, size * 0.08, -shaft, shaft, ARGB_WHITE);
		cellBar(drawing, cx, cy, ux, uz, size * 0.08, size * 0.19, -size * 0.12, size * 0.12, ARGB_WHITE);
		cellBar(drawing, cx, cy, ux, uz, size * 0.19, size * 0.28, -size * 0.08, size * 0.08, ARGB_WHITE);
		cellBar(drawing, cx, cy, ux, uz, size * 0.28, size * 0.36, -size * 0.04, size * 0.04, ARGB_WHITE);
	}

	/** direction = +1 左转，-1 右转。 */
	private void drawTurnArrow(GuiDrawing drawing, double cx, double cy, double ux, double uz,
			double lx, double lz, double size, double direction) {
		final double thickness = Math.max(1.0, Math.round(size * 0.05));
		// 竖杆：从后方到拐点
		cellBar(drawing, cx, cy, ux, uz, -size * 0.30, size * 0.05, -thickness, thickness, ARGB_WHITE);
		// 横向拐臂
		cellBar(drawing, cx, cy, ux, uz, size * 0.05 - thickness, size * 0.05 + thickness,
				direction * 0.01 * size, direction * 0.17 * size, ARGB_WHITE);
		// 箭头：三级阶梯，指向侧面
		for (int step = 0; step < 3; step++) {
			final double from = direction * size * (0.17 + step * 0.055);
			final double to = direction * size * (0.225 + step * 0.055);
			final double half = Math.max(1.0, Math.round(size * (0.12 - step * 0.035)));
			cellBar(drawing, cx, cy, ux, uz, size * 0.05 - half, size * 0.05 + half,
					Math.min(from, to), Math.max(from, to), ARGB_WHITE);
		}
	}

	/** U 形掉头箭头：右侧上行、顶部横梁、左侧下行，箭头在左、朝后（与灯面模型同向）。 */
	private void drawUturnArrow(GuiDrawing drawing, double cx, double cy, double ux, double uz,
			double lx, double lz, double size) {
		final double thickness = Math.max(1.0, Math.round(size * 0.05));
		final double lane = size * 0.13;
		// 右（-left）侧长柄，从后方一直上来
		cellBar(drawing, cx, cy, ux, uz, -size * 0.26, size * 0.12, -lane - thickness, -lane + thickness,
				ARGB_WHITE);
		// 顶部横梁
		cellBar(drawing, cx, cy, ux, uz, size * 0.12 - thickness, size * 0.12 + thickness, -lane - thickness,
				lane + thickness, ARGB_WHITE);
		// 左（+left）侧短柄，收到箭头处
		cellBar(drawing, cx, cy, ux, uz, -size * 0.18, size * 0.12, lane - thickness, lane + thickness,
				ARGB_WHITE);
		// 箭头：三级阶梯，指向后方，落在左侧短柄末端
		for (int step = 0; step < 3; step++) {
			final double from = -size * (0.18 + step * 0.055);
			final double to = -size * (0.235 + step * 0.055);
			final double half = Math.max(1.0, Math.round(size * (0.12 - step * 0.035)));
			cellBar(drawing, cx, cy, ux, uz, Math.min(from, to), Math.max(from, to), lane - half,
					lane + half, ARGB_WHITE);
		}
	}

	/**
	 * 在 (forward, left) 坐标系里画一个矩形：forward 从 a1 到 a2，left 从 b1 到 b2。
	 */
	private void cellBar(GuiDrawing drawing, double cx, double cy, double ux, double uz, double a1, double a2,
			double b1, double b2, int color) {
		final double lx = uz;
		final double lz = -ux;
		final double x1 = cx + ux * a1 + lx * b1;
		final double y1 = cy + uz * a1 + lz * b1;
		final double x2 = cx + ux * a2 + lx * b2;
		final double y2 = cy + uz * a2 + lz * b2;
		drawing.drawRectangle(Math.min(x1, x2), Math.min(y1, y2), Math.max(x1, x2), Math.max(y1, y2), color);
	}

	private boolean lightContains(LightMark light, double mouseX, double mouseY) {
		final double left = Math.min(projectX(light.x()), projectX(light.x() + 1));
		final double right = Math.max(projectX(light.x()), projectX(light.x() + 1));
		final double top = Math.min(projectY(light.z()), projectY(light.z() + 1));
		final double bottom = Math.max(projectY(light.z()), projectY(light.z() + 1));
		final double pad = 1.5;
		return mouseX >= left - pad && mouseX <= right + pad && mouseY >= top - pad && mouseY <= bottom + pad;
	}

	/** 一级界面的实时灯色：绿 / 红 / 黄，黄闪的暗半周期与“关”都是灰；绿灯末 3 秒跟着灭-亮闪。 */
	private int liveLightColor(LightMark light) {
		final Level level = Minecraft.getInstance().level;
		if (level == null) {
			return ARGB_GRAY;
		}
		// 灯方块在扫描时就记下来了，每帧不用再查一次方块状态
		final long gameTime = level.getGameTime();
		final BlockPos pos = new BlockPos(light.x(), light.y(), light.z());
		Display display = CustomPhaseClientData.displayAt(level, pos, gameTime);
		int greenRemaining = -1;
		if (display == null) {
			final TrafficLightC3Block block = light.block();
			display = block == null ? Display.OFF : block.phaseAt(level, pos, gameTime);
			if (block instanceof TrafficLightR2PlanBlock pedestrian) {
				greenRemaining = pedestrian.greenRemaining(gameTime);
			} else if (block instanceof TrafficLightPlanBlock plan && display.isGreenFamily()) {
				greenRemaining = TrafficLightPlan.greenRemaining(plan.preset(), plan.axis(),
						plan.function(), gameTime);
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

	// ---------------------------------------------------------------- 地图坐标

	private int mapWidth() {
		return Math.max(1, this.width - PANEL);
	}

	private double mapScale() {
		if (fieldScale != null) {
			try {
				return fieldScale.getDouble(this.widgetMap);
			} catch (Exception ignored) {
			}
		}
		return this.trackedScale;
	}

	private double mapCenterX() {
		if (fieldCenterX != null) {
			try {
				return fieldCenterX.getDouble(this.widgetMap);
			} catch (Exception ignored) {
			}
		}
		return this.trackedCenterX;
	}

	private double mapCenterZ() {
		if (fieldCenterY != null) {
			try {
				return fieldCenterY.getDouble(this.widgetMap);
			} catch (Exception ignored) {
			}
		}
		return this.trackedCenterZ;
	}

	private double projectX(double worldX) {
		return PANEL + mapWidth() / 2.0 + (worldX - this.frameCenterX) * this.frameScale;
	}

	private double projectY(double worldZ) {
		return this.height / 2.0 + (worldZ - this.frameCenterZ) * this.frameScale;
	}

	private int worldX(double mouseX) {
		return (int) Math.floor((mouseX - PANEL - mapWidth() / 2.0) / this.frameScale + this.frameCenterX);
	}

	private int worldZ(double mouseY) {
		return (int) Math.floor((mouseY - this.height / 2.0) / this.frameScale + this.frameCenterZ);
	}

	private boolean insideMap(double mouseX, double mouseY) {
		return mouseX >= PANEL && mouseX < this.width && mouseY >= 0 && mouseY < this.height;
	}

	// ---------------------------------------------------------------- 列表

	@Override
	public void tick2() {
		this.nameField.tick2();
		this.secondsField.tick2();
		this.refreshList();
		this.dashboardList.tick();
		// 相位页拖动地图跨过区块：按新中心补扫一次，大路口也得能点到远处的灯
		if ((this.mode == Mode.CREATE_PHASE || this.mode == Mode.EDIT_PHASE) && this.selected != null) {
			final int chunkX = ((int) Math.floor(mapCenterX())) >> 4;
			final int chunkZ = ((int) Math.floor(mapCenterZ())) >> 4;
			if (chunkX != this.lightsChunkX || chunkZ != this.lightsChunkZ) {
				this.scanLights(this.selected);
			}
		}
	}

	/**
	 * 列表内容摘要：内容没变就不重建。
	 *
	 * <p>tick 里每个游戏刻都会调一次刷新（要跟上服务端同步），但 {@code setData} 会重建整张列表；
	 * 用摘要挡掉这些空刷新，列表就不会 20 次/秒地重排。</p>
	 */
	private long listSignature() {
		long hash = 1469598103934665603L;
		hash = (hash ^ this.mode.ordinal()) * 1099511628211L;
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
		final long signature = listSignature();
		if (signature == this.listSignature) {
			return;
		}
		this.listSignature = signature;
		final List<CustomPhaseJunction> junctions = CustomPhaseClientData.junctions();
		if (this.mode == Mode.JUNCTIONS || this.mode == Mode.DRAW_JUNCTION) {
			final ObjectArrayList<DashboardListItem> items = new ObjectArrayList<>();
			for (CustomPhaseJunction junction : junctions) {
				items.add(new DashboardListItem(junction.id(), junction.name(), junction.color()));
			}
			this.dashboardList.setData(items, true, true, true, false, false, true);
		} else if (this.selected != null) {
			final List<CustomPhaseJunction.Phase> phases = this.selected.phases();
			final ObjectArrayList<DashboardListItem> items = new ObjectArrayList<>();
			for (int i = 0; i < phases.size(); i++) {
				CustomPhaseJunction.Phase phase = phases.get(i);
				items.add(new DashboardListItem(i, (i + 1) + ". " + phase.name() + " " + phase.seconds() + "s",
						phase.color()));
			}
			this.dashboardList.setData(items, false, false, true, false, false, true);
		}
	}

	private CustomPhaseJunction findJunction(long id) {
		for (CustomPhaseJunction junction : CustomPhaseClientData.junctions()) {
			if (junction.id() == id) {
				return junction;
			}
		}
		return null;
	}

	private void onFind(DashboardListItem item, int index) {
		if (this.mode == Mode.JUNCTIONS) {
			CustomPhaseJunction junction = findJunction(item.id);
			if (junction != null) {
				this.centerOn((junction.minX() + junction.maxX()) / 2, (junction.minZ() + junction.maxZ()) / 2);
			}
		}
	}

	private void onDrawArea(DashboardListItem item, int index) {
		if (this.mode != Mode.JUNCTIONS) {
			return;
		}
		CustomPhaseJunction junction = findJunction(item.id);
		if (junction != null) {
			beginJunctionDraft(junction.copy(), true);
		}
	}

	private void onEdit(DashboardListItem item, int index) {
		if (this.mode == Mode.JUNCTIONS) {
			CustomPhaseJunction junction = findJunction(item.id);
			if (junction != null) {
				enterJunction(junction);
			}
		} else if (this.selected != null && index >= 0 && index < this.selected.phases().size()) {
			beginPhaseDraft(index);
		}
	}

	private void onDelete(DashboardListItem item, int index) {
		if (this.mode == Mode.JUNCTIONS) {
			// 删路口走 MTR 仪表板同款确认框；删相位不确认
			final CustomPhaseJunction junction = findJunction(item.id);
			final String name = junction == null ? item.getName(false) : junction.name();
			final int id = (int) item.id;
			Minecraft.getInstance().setScreen(
					new DeleteConfirmationScreen(() -> CustomPhaseClientData.sendDelete(id), name, this));
		} else if (this.selected != null && index >= 0 && index < this.selected.phases().size()) {
			this.selected.phases().remove(index);
			this.selected.invalidate();
			this.refreshList();
			CustomPhaseClientData.sendUpdate(this.selected.copy());
		}
	}

	// ---------------------------------------------------------------- 一级：路口

	private void onAdd() {
		final int centerX = worldX(PANEL + mapWidth() / 2.0);
		final int centerZ = worldZ(this.height / 2.0);
		if (this.mode == Mode.JUNCTIONS) {
			beginJunctionDraft(new CustomPhaseJunction(-1,
					"路口" + (CustomPhaseClientData.junctions().size() + 1), DEFAULT_COLOR,
					centerX, centerZ, centerX, centerZ), false);
		} else if (this.mode == Mode.PHASES && this.selected != null) {
			beginPhaseDraft(-1);
		}
	}

	private void beginJunctionDraft(CustomPhaseJunction junction, boolean existing) {
		this.draft = junction;
		this.draftExisting = existing;
		this.hasRect = existing;
		this.mode = Mode.DRAW_JUNCTION;
		this.nameField.setText2(junction.name());
		this.colorSelector.setColor(junction.color());
		this.layout();
	}

	private void enterJunction(CustomPhaseJunction junction) {
		this.selected = junction.copy();
		this.phaseDraft = null;
		this.phaseIndex = -1;
		this.lights.clear();
		// 地图中心不在这个路口里时先挪过去：相位页只扫地图中心这一片灯位，
		// 不挪过去的话从列表进一个远处路口会一盏灯都看不到。
		if (!junction.contains((int) Math.floor(mapCenterX()), (int) Math.floor(mapCenterZ()))) {
			this.centerOn((junction.minX() + junction.maxX() + 1) / 2.0,
					(junction.minZ() + junction.maxZ() + 1) / 2.0);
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
		if (target == Mode.JUNCTIONS) {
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
			this.phaseDraft = new CustomPhaseJunction.Phase(
					"相位" + (this.selected.phases().size() + 1), DEFAULT_COLOR, 30);
			// 接着上一个相位往下排：新相位默认继承上一相位的红/绿，保证操作连贯
			if (!this.selected.phases().isEmpty()) {
				final CustomPhaseJunction.Phase previous =
						this.selected.phases().get(this.selected.phases().size() - 1);
				this.phaseDraft.green().addAll(previous.green());
				this.phaseDraft.red().addAll(previous.red());
				this.phaseDraft.off().addAll(previous.off());
			}
		}
		this.mode = index >= 0 ? Mode.EDIT_PHASE : Mode.CREATE_PHASE;
		this.nameField.setText2(this.phaseDraft.name());
		this.secondsField.setText2(Integer.toString(this.phaseDraft.seconds()));
		this.colorSelector.setColor(this.phaseDraft.color());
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
		// 「完成」= 立刻把当前路口整份相位表应用出去（不用再退回一级按路口）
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

	private void onColorPicked() {
		final int color = this.colorSelector.getColor();
		if (this.phaseDraft != null) {
			this.phaseDraft.setColor(color);
		} else if (this.draft != null) {
			this.draft.setColor(color);
		}
	}

	/** 扫描路口范围内的相位 5 灯头（车道灯 + 人行灯），记录坐标与朝向。 */
	private void scanLights(CustomPhaseJunction junction) {
		this.lights.clear();
		this.lightsChunkX = ((int) Math.floor(mapCenterX())) >> 4;
		this.lightsChunkZ = ((int) Math.floor(mapCenterZ())) >> 4;
		collectLights(junction, this.lights);
	}

	/** 一级地图用：把所有路口的相位 5 灯头缓存下来，路口表变了、或地图挪过一段才重扫。 */
	private void ensureAllLights() {
		final List<CustomPhaseJunction> junctions = CustomPhaseClientData.junctions();
		final LocalPlayer player = Minecraft.getInstance().player;
		// 灯位按地图中心取一片，而不是按路口面积整片扫：路口再大，扫描量也是固定的。
		final int chunkCenterX = ((int) Math.floor(mapCenterX())) >> 4;
		final int chunkCenterZ = ((int) Math.floor(mapCenterZ())) >> 4;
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
			scanWindow(level, aroundX - NEARBY_HALF, aroundZ - NEARBY_HALF,
					aroundX + NEARBY_HALF, aroundZ + NEARBY_HALF, nearby);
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
		final int centerX = (int) Math.floor(mapCenterX());
		final int centerZ = (int) Math.floor(mapCenterZ());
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
	 * 所以路口范围可以任意大。每列只取一盏灯（同一列上下多盏取最下面那盏）。
	 * 只收相位 5 的灯头——车道灯与人行灯都算。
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
				TrafficLightPlan.FLASHING_PRESET, (TrafficLightC3Block) state.getBlock(), pedestrian);
	}

	/** 点灯弹出小菜单（从上到下：绿 / 红 / 关），比直接轮询切换更好确认。 */
	private void openPopup(LightMark light, double mouseX, double mouseY) {
		if (this.phaseDraft == null || light == null) {
			return;
		}
		if (this.mode != Mode.CREATE_PHASE && this.mode != Mode.EDIT_PHASE) {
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
		final int state = light.pedestrian()
				? switch (row) {
					case 0 -> CustomPhaseJunction.LIGHT_GREEN;
					case 1 -> CustomPhaseJunction.LIGHT_RED;
					case 2 -> CustomPhaseJunction.LIGHT_OFF;
					default -> -1;
				}
				: switch (row) {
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

	private void drawPopup(GuiDrawing drawing, GraphicsHolder graphicsHolder) {
		final int x = (int) this.popupX;
		final int y = (int) this.popupY;
		final int rows = this.popupRows;
		final int h = POPUP_ROW * rows;
		drawing.beginDrawingRectangle();
		drawing.drawRectangle(x, y, x + POPUP_WIDTH, y + h, 0xFF1E1E1E);
		drawing.drawRectangle(x, y, x + POPUP_WIDTH, y + 1, 0xFF8A8A8A);
		drawing.drawRectangle(x, y + h - 1, x + POPUP_WIDTH, y + h, 0xFF8A8A8A);
		drawing.drawRectangle(x, y, x + 1, y + h, 0xFF8A8A8A);
		drawing.drawRectangle(x + POPUP_WIDTH - 1, y, x + POPUP_WIDTH, y + h, 0xFF8A8A8A);
		for (int row = 1; row < rows; row++) {
			drawing.drawRectangle(x + 4, y + row * POPUP_ROW, x + POPUP_WIDTH - 4, y + row * POPUP_ROW + 1,
					0xFF565656);
		}
		final int[] colors = { ARGB_GREEN, ARGB_RED, ARGB_GRAY, ARGB_AMBER };
		for (int row = 0; row < rows; row++) {
			drawing.drawRectangle(x + 6, y + row * POPUP_ROW + 5, x + 14, y + row * POPUP_ROW + 13, colors[row]);
			drawing.drawRectangle(x + 6, y + row * POPUP_ROW + 5, x + 14, y + row * POPUP_ROW + 6, 0xFF000000);
		}
		drawing.finishDrawingRectangle();
		final String[] labels = { "绿", "红", "关", "闪" };
		for (int row = 0; row < rows; row++) {
			graphicsHolder.drawText(labels[row], x + 20, y + row * POPUP_ROW + 5, ARGB_WHITE, true,
					GraphicsHolder.getDefaultLight());
		}
	}

	/** 点到哪个灯像素：先按格子命中，点偏一点就取最近的一盏。 */
	private LightMark lightAt(double mouseX, double mouseY) {
		LightMark nearest = null;
		double bestDistance = 6.0 * 6.0;
		for (LightMark light : this.lights.values()) {
			final double left = Math.min(projectX(light.x()), projectX(light.x() + 1));
			final double right = Math.max(projectX(light.x()), projectX(light.x() + 1));
			final double top = Math.min(projectY(light.z()), projectY(light.z() + 1));
			final double bottom = Math.max(projectY(light.z()), projectY(light.z() + 1));
			if (mouseX >= left - 1.0 && mouseX <= right + 1.0 && mouseY >= top - 1.0 && mouseY <= bottom + 1.0) {
				return light;
			}
			final double dx = projectX(light.x() + 0.5) - mouseX;
			final double dy = projectY(light.z() + 0.5) - mouseY;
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
	public boolean mouseClicked2(double mouseX, double mouseY, int button) {
		if (this.popupVisible) {
			final boolean inside = mouseX >= this.popupX && mouseX <= this.popupX + POPUP_WIDTH
					&& mouseY >= this.popupY && mouseY <= this.popupY + POPUP_ROW * this.popupRows;
			if (inside && button == 0) {
				applyPopupOption((int) ((mouseY - this.popupY) / POPUP_ROW));
			} else {
				closePopup();
			}
			return true;
		}
		if (button == 0 && this.insideMap(mouseX, mouseY)) {
			if (this.mode == Mode.DRAW_JUNCTION) {
				this.dragging = true;
				this.dragStartX = worldX(mouseX);
				this.dragStartZ = worldZ(mouseY);
				this.dragEndX = this.dragStartX;
				this.dragEndZ = this.dragStartZ;
				updateDraftRect();
				return true;
			}
			if (this.mode == Mode.CREATE_PHASE || this.mode == Mode.EDIT_PHASE) {
				// 先记下按下的灯，交给 MTR 的地图进入拖拽状态；
				// 松开时没移动才算点灯，移动了就是拖动地图。
				this.pressInMap = true;
				this.pressDragged = false;
				this.pressX = mouseX;
				this.pressY = mouseY;
				this.pressLight = this.lightAt(mouseX, mouseY);
				super.mouseClicked2(mouseX, mouseY, button);
				return true;
			}
		}
		final boolean handled = super.mouseClicked2(mouseX, mouseY, button);
		// 按钮里可能改了缩放（± 按钮），这是玩家自己的操作，记成新视图
		this.captureView();
		return handled;
	}

	@Override
	public boolean mouseDragged2(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
		if (this.dragging && this.mode == Mode.DRAW_JUNCTION) {
			this.dragEndX = worldX(Math.max(PANEL, Math.min(this.width - 1, mouseX)));
			this.dragEndZ = worldZ(Math.max(0, Math.min(this.height - 1, mouseY)));
			updateDraftRect();
			return true;
		}
		if (this.pressInMap && (Math.abs(mouseX - this.pressX) > 3.0 || Math.abs(mouseY - this.pressY) > 3.0)) {
			this.pressDragged = true;
		}
		if (this.mode != Mode.DRAW_JUNCTION && this.insideMap(mouseX, mouseY)) {
			final double scale = Math.max(0.0078125, mapScale());
			this.trackedCenterX -= deltaX / scale;
			this.trackedCenterZ -= deltaY / scale;
		}
		final boolean dragged = super.mouseDragged2(mouseX, mouseY, button, deltaX, deltaY);
		// 这是玩家手动拖动地图，把新位置记成锁定视图
		this.captureView();
		return dragged;
	}

	@Override
	public boolean mouseReleased2(double mouseX, double mouseY, int button) {
		if (this.dragging) {
			this.dragging = false;
			return true;
		}
		final boolean pressed = this.pressInMap;
		final boolean moved = this.pressDragged;
		final LightMark light = this.pressLight;
		this.pressInMap = false;
		this.pressDragged = false;
		this.pressLight = null;
		final boolean handled = super.mouseReleased2(mouseX, mouseY, button);
		if (pressed && !moved && light != null) {
			openPopup(light, mouseX, mouseY);
		}
		return handled || pressed;
	}

	@Override
	public void mouseMoved2(double mouseX, double mouseY) {
		this.dashboardList.mouseMoved(mouseX, mouseY);
		super.mouseMoved2(mouseX, mouseY);
	}

	@Override
	public boolean mouseScrolled2(double mouseX, double mouseY, double amount) {
		this.dashboardList.mouseScrolled(mouseX, mouseY, amount);
		if (this.insideMap(mouseX, mouseY)) {
			// 兜底投影同步：完全照 MTR 的缩放公式走一遍
			final double oldScale = Math.max(0.0078125, mapScale());
			final double offsetX = mouseX - PANEL - mapWidth() / 2.0;
			final double offsetZ = mouseY - this.height / 2.0;
			if (oldScale > 0.0078125 && amount < 0.0) {
				this.trackedCenterX -= offsetX / oldScale;
				this.trackedCenterZ -= offsetZ / oldScale;
			}
			final double newScale = Math.min(64.0, Math.max(0.0078125, oldScale * Math.pow(2.0, amount)));
			if (oldScale < 64.0 && amount > 0.0) {
				this.trackedCenterX += offsetX / newScale;
				this.trackedCenterZ += offsetZ / newScale;
			}
			this.trackedScale = newScale;
		}
		final boolean scrolled = super.mouseScrolled2(mouseX, mouseY, amount);
		if (this.insideMap(mouseX, mouseY)) {
			// 玩家自己滚的缩放，记成新视图
			this.captureView();
		}
		return scrolled;
	}

	private void updateDraftRect() {
		if (this.draft != null) {
			this.draft.setRect(this.dragStartX, this.dragStartZ, this.dragEndX, this.dragEndZ);
			this.hasRect = true;
		}
	}

	@Override
	public boolean keyPressed2(int keyCode, int scanCode, int modifiers) {
		if (keyCode == 256 && this.popupVisible) {
			closePopup();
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
		return super.keyPressed2(keyCode, scanCode, modifiers);
	}

	@Override
	public void onClose2() {
		this.widgetMap.onClose();
		super.onClose2();
	}
}
