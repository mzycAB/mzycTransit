package com.mzycab.mzyctransit.client.picture;

import com.mzycab.mzyctransit.picture.PictureLibrary;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 游戏内图片 / 视频库界面：默认缩略图视图固定横向 4 个 × 纵向 2 个（共 8 格），第一个位置固定是「+」导入卡片，
 * 后面是缩略图 + 名字；右上角可切换「缩略图 / 行」视图与「名字 / 时间」排序，左上角有搜索栏。
 * 左键选择（选中后关闭界面，右键混凝土片即可贴上）；右键第一次框住、再次右键同一张删除；滚轮翻页；Esc 关闭。
 */
public class PictureLibraryScreen extends Screen {
	private static final int PANEL_MARGIN_X = 10;
	private static final int PANEL_MARGIN_Y = 8;
	private static final int TITLE_HEIGHT = 46;
	private static final int CONTROL_Y_OFFSET = 22;
	private static final int CONTROL_H = 16;
	private static final int VIEW_BTN_W = 52;
	private static final int SORT_BTN_W = 48;
	private static final int COLUMNS = 4;
	private static final int ROWS = 2;
	private static final int CARD_GAP = 4;
	private static final int MAX_CELL_W = 88;
	private static final int MAX_CELL_H = 84;
	private static final int MIN_CELL_W = 44;
	private static final int MIN_CELL_H = 40;
	private static final int ROW_CARD_H = 24;
	private static final int ROW_GAP = 4;
	private static final int ROW_STEP = ROW_CARD_H + ROW_GAP;
	private static final int COLOR_DIM = 0x66000000;
	private static final int COLOR_PANEL = 0xF01E222C;
	private static final int COLOR_CARD = 0xFF2A3040;
	private static final int COLOR_HOVER = 0xFF3D6E9C;
	private static final int COLOR_SEPARATOR = 0xFF6E7688;
	private static final int COLOR_SELECTED = 0xFF2BD46A;
	private static final int COLOR_SELECTED_BG = 0xFF214A33;
	private static final int COLOR_MULTI = 0xFF5BB8FF;
	private static final int COLOR_MULTI_BG = 0xFF244A66;
	private static final int COLOR_MARQUEE_FILL = 0x334FC3F7;
	private static final int COLOR_MARQUEE_BORDER = 0xFF8FD3FF;
	private static final int COLOR_SCROLL_TRACK = 0xFF3E4658;
	private static final int COLOR_SCROLL_THUMB = 0xFFC6CCDA;
	private static final int COLOR_DELETE_ARMED = 0xFFFF5A5A;
	private static final int COLOR_DELETE_ARMED_BG = 0xFF5A2424;

	private enum ViewMode {
		GRID, LIST
	}

	private static ViewMode viewMode = ViewMode.GRID;

	private int scroll;
	/** 第一次右键框住的待删除条目 id 集合（框选多个后一次右键框住全部，再右键删除全部）。 */
	private final Set<String> pendingDeleteIds = new LinkedHashSet<>();
	/** 空白处拖动框选出的多个条目 id；右键其中任意一个再双击确认即可批量删除。 */
	private final Set<String> multiSelected = new LinkedHashSet<>();
	private boolean marqueePressed;
	private boolean marqueeActive;
	private double marqueeStartX;
	private double marqueeStartY;
	private double marqueeEndX;
	private double marqueeEndY;
	private String searchText = "";
	private EditBox searchBox;
	private List<PictureLibrary.Entry> visibleCacheBase;
	private String visibleCacheQuery;
	private List<PictureLibrary.Entry> visibleCache;

	public PictureLibraryScreen() {
		super(Component.translatable("screen.mzyctransit.picture_library"));
	}

	public static void open() {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.player == null) {
			return;
		}
		if (minecraft.screen instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?> container) {
			// 从背包 / 创造栏界面进入图库时先把容器界面正常关掉（发关闭容器包），避免物品栏卡在打开状态
			container.onClose();
		}
		minecraft.setScreen(new PictureLibraryScreen());
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	protected void init() {
		super.init();
		this.searchBox = new EditBox(this.font, this.searchX(), this.searchY(), this.searchW(), CONTROL_H,
				Component.empty());
		this.searchBox.setMaxLength(100);
		this.searchBox.setHint(Component.translatable("screen.mzyctransit.picture_library.search_hint"));
		this.searchBox.setResponder(text -> {
			if (!text.equals(this.searchText)) {
				this.searchText = text;
				this.scroll = 0;
				this.pendingDeleteIds.clear();
				this.multiSelected.clear();
				this.visibleCache = null;
			}
		});
		this.searchBox.setValue(this.searchText);
		this.addRenderableWidget(this.searchBox);
	}

	// ------------------------------------------------------------------ 布局

	private int panelX() {
		return PANEL_MARGIN_X;
	}

	private int panelY() {
		return PANEL_MARGIN_Y;
	}

	private int panelW() {
		return Math.max(120, this.width - PANEL_MARGIN_X * 2);
	}

	private int panelH() {
		return Math.max(80, this.height - PANEL_MARGIN_Y * 2);
	}

	private int gridLeft() {
		return this.panelX() + 10;
	}

	private int gridTop() {
		return this.panelY() + TITLE_HEIGHT;
	}

	private int scrollTrackX() {
		return this.panelX() + this.panelW() - 9;
	}

	private int gridRight() {
		return this.scrollTrackX() - 4;
	}

	private int gridBottom() {
		return this.panelY() + this.panelH() - 8;
	}

	private int gridWidth() {
		return Math.max(1, this.gridRight() - this.gridLeft());
	}

	private int searchX() {
		return this.panelX() + 10;
	}

	private int searchY() {
		return this.panelY() + CONTROL_Y_OFFSET;
	}

	private int searchW() {
		return Math.max(40, this.viewButtonX() - 8 - this.searchX());
	}

	private int sortButtonX() {
		return this.panelX() + this.panelW() - 12 - SORT_BTN_W;
	}

	private int sortButtonY() {
		return this.panelY() + CONTROL_Y_OFFSET;
	}

	private int viewButtonX() {
		return this.sortButtonX() - 4 - VIEW_BTN_W;
	}

	private int viewButtonY() {
		return this.sortButtonY();
	}

	private boolean isOverSortButton(double mouseX, double mouseY) {
		int bx = this.sortButtonX();
		int by = this.sortButtonY();
		return mouseX >= bx && mouseX < bx + SORT_BTN_W && mouseY >= by && mouseY < by + CONTROL_H;
	}

	private boolean isOverViewButton(double mouseX, double mouseY) {
		int bx = this.viewButtonX();
		int by = this.viewButtonY();
		return mouseX >= bx && mouseX < bx + VIEW_BTN_W && mouseY >= by && mouseY < by + CONTROL_H;
	}

	private int columns() {
		return viewMode == ViewMode.GRID ? COLUMNS : 1;
	}

	private int visibleRows() {
		if (viewMode == ViewMode.GRID) {
			return ROWS;
		}
		int available = Math.max(1, this.gridBottom() - this.gridTop() + ROW_GAP);
		return Math.max(1, available / ROW_STEP);
	}

	/** 单格步进宽度（含 4px 间隔）：最多 88，窗口更窄时按 4 等分自动缩小，保证横向能放下 4 个。 */
	private int cellW() {
		int available = Math.max(1, this.gridRight() - this.gridLeft() + CARD_GAP);
		return Math.max(MIN_CELL_W, Math.min(MAX_CELL_W, available / COLUMNS));
	}

	/** 单格步进高度：最多 84，窗口更矮时按 2 等分自动缩小，保证纵向能放下 2 个。 */
	private int cellH() {
		int available = Math.max(1, this.gridBottom() - this.gridTop() + CARD_GAP);
		return Math.max(MIN_CELL_H, Math.min(MAX_CELL_H, available / ROWS));
	}

	private int innerW() {
		return Math.max(1, this.cellW() - CARD_GAP);
	}

	private int innerH() {
		return Math.max(1, this.cellH() - CARD_GAP);
	}

	private int gridStartX(int cols) {
		int blockWidth = cols * this.cellW() - CARD_GAP;
		int available = this.gridRight() - this.gridLeft();
		return this.gridLeft() + Math.max(0, (available - blockWidth) / 2);
	}

	private int gridStartY() {
		int blockHeight = ROWS * this.cellH() - CARD_GAP;
		int available = this.gridBottom() - this.gridTop();
		return this.gridTop() + Math.max(0, (available - blockHeight) / 2);
	}

	private int rowStartY(int rows) {
		int blockHeight = rows * ROW_STEP - ROW_GAP;
		int available = this.gridBottom() - this.gridTop();
		return this.gridTop() + Math.max(0, (available - blockHeight) / 2);
	}

	private int maxScroll(int slotCount, int cols, int rows) {
		int totalRows = (slotCount + cols - 1) / cols;
		return Math.max(0, totalRows - rows);
	}

	/** 按搜索框内容过滤后的条目（保持当前排序；按名字 / id 忽略大小写包含匹配）。 */
	private List<PictureLibrary.Entry> visibleEntries() {
		List<PictureLibrary.Entry> base = PictureClientData.availableEntries();
		String query = this.searchText == null ? "" : this.searchText.trim().toLowerCase(Locale.ROOT);
		if (this.visibleCache != null && this.visibleCacheBase == base && query.equals(this.visibleCacheQuery)) {
			return this.visibleCache;
		}
		List<PictureLibrary.Entry> result = new ArrayList<>();
		if (query.isEmpty()) {
			result.addAll(base);
		} else {
			for (PictureLibrary.Entry entry : base) {
				if (entry.name().toLowerCase(Locale.ROOT).contains(query)
						|| entry.id().toLowerCase(Locale.ROOT).contains(query)) {
					result.add(entry);
				}
			}
		}
		this.visibleCacheBase = base;
		this.visibleCacheQuery = query;
		this.visibleCache = List.copyOf(result);
		return this.visibleCache;
	}

	/**
	 * 当前鼠标位置对应的格子下标（0 = 第一个位置的「+」导入卡片，1..n = 过滤后的图库条目）；不在任何卡片上返回 -1。
	 */
	private int slotAt(double mouseX, double mouseY) {
		List<PictureLibrary.Entry> entries = this.visibleEntries();
		int slotCount = entries.size() + 1;
		int cols = this.columns();
		int rows = this.visibleRows();
		int scrolled = Mth.clamp(this.scroll, 0, this.maxScroll(slotCount, cols, rows));
		if (viewMode == ViewMode.LIST) {
			int startX = this.gridLeft();
			int startY = this.rowStartY(rows);
			int width = this.gridWidth();
			if (mouseX < startX || mouseX >= startX + width || mouseY < startY) {
				return -1;
			}
			int rowOnScreen = (int) Math.floor((mouseY - startY) / ROW_STEP);
			if (rowOnScreen < 0 || rowOnScreen >= rows || mouseY >= startY + rowOnScreen * ROW_STEP + ROW_CARD_H) {
				return -1;
			}
			int slot = rowOnScreen + scrolled;
			return slot >= 0 && slot < slotCount ? slot : -1;
		}
		int startX = this.gridStartX(cols);
		int startY = this.gridStartY();
		int cellW = this.cellW();
		int cellH = this.cellH();
		int col = (int) Math.floor((mouseX - startX) / cellW);
		int rowOnScreen = (int) Math.floor((mouseY - startY) / cellH);
		if (mouseX < startX || col < 0 || col >= cols || rowOnScreen < 0 || rowOnScreen >= rows) {
			return -1;
		}
		int cardX = startX + col * cellW;
		int cardY = startY + rowOnScreen * cellH;
		if (mouseX >= cardX + this.innerW() || mouseY >= cardY + this.innerH()) {
			return -1;
		}
		int slot = (rowOnScreen + scrolled) * cols + col;
		return slot >= 0 && slot < slotCount ? slot : -1;
	}

	// ------------------------------------------------------------------ 绘制

	private void drawButton(GuiGraphics guiGraphics, int x, int y, int width, Component label, boolean hovered) {
		guiGraphics.fill(x, y, x + width, y + CONTROL_H, hovered ? COLOR_HOVER : COLOR_CARD);
		guiGraphics.fill(x, y + CONTROL_H - 1, x + width, y + CONTROL_H, COLOR_SEPARATOR);
		guiGraphics.drawCenteredString(this.font, label, x + width / 2, y + 4, 0xFFFFFFFF);
	}

	@Override
	public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
		// 每帧同步搜索框（EditBox 输入字符后立即更新筛选，不依赖回车 / 失焦）
		this.syncSearchFromBox();
		guiGraphics.fill(0, 0, this.width, this.height, COLOR_DIM);
		final int px = this.panelX();
		final int py = this.panelY();
		final int pw = this.panelW();
		final int ph = this.panelH();
		guiGraphics.fill(px - 2, py - 2, px + pw + 2, py + ph + 2, 0xFF000000);
		guiGraphics.fill(px, py, px + pw, py + ph, COLOR_PANEL);
		guiGraphics.drawCenteredString(this.font, this.title, this.width / 2, py + 6, 0xFFFFFFFF);

		// 右上角：视图切换按钮（缩略图 / 行）+ 排序按钮（名字 / 时间）
		Component viewLabel = Component.translatable(viewMode == ViewMode.GRID
				? "screen.mzyctransit.picture_library.view_grid"
				: "screen.mzyctransit.picture_library.view_list");
		this.drawButton(guiGraphics, this.viewButtonX(), this.viewButtonY(), VIEW_BTN_W, viewLabel,
				this.isOverViewButton(mouseX, mouseY));
		Component sortLabel = Component.translatable(PictureSorting.mode() == PictureSorting.Mode.NAME
				? "screen.mzyctransit.picture_library.sort_name"
				: "screen.mzyctransit.picture_library.sort_time");
		this.drawButton(guiGraphics, this.sortButtonX(), this.sortButtonY(), SORT_BTN_W, sortLabel,
				this.isOverSortButton(mouseX, mouseY));

		List<PictureLibrary.Entry> entries = this.visibleEntries();
		int slotCount = entries.size() + 1;
		int cols = this.columns();
		int rows = this.visibleRows();
		int maxScroll = this.maxScroll(slotCount, cols, rows);
		this.scroll = Mth.clamp(this.scroll, 0, maxScroll);
		PictureLibrary.Entry selectedEntry = PictureClientData.selectedEntry();
		if (viewMode == ViewMode.GRID) {
			this.renderGrid(guiGraphics, mouseX, mouseY, entries, selectedEntry, cols, rows);
		} else {
			this.renderList(guiGraphics, mouseX, mouseY, entries, selectedEntry, rows);
		}

		if (maxScroll > 0) {
			int trackX = this.scrollTrackX();
			int trackY = this.gridTop();
			int trackH = Math.max(1, this.gridBottom() - this.gridTop());
			guiGraphics.fill(trackX, trackY, trackX + 3, trackY + trackH, COLOR_SCROLL_TRACK);
			int totalRows = (slotCount + cols - 1) / cols;
			int scrollThumbH = Math.min(trackH, Math.max(16, trackH * rows / Math.max(1, totalRows)));
			int scrollThumbY = trackY + (trackH - scrollThumbH) * this.scroll / maxScroll;
			guiGraphics.fill(trackX, scrollThumbY, trackX + 3, scrollThumbY + scrollThumbH, COLOR_SCROLL_THUMB);
		}
		// 绘制框选矩形（空白处拖动时显示）
		if (this.marqueePressed && this.marqueeActive) {
			int[] rect = this.clampedMarqueeRect();
			int x1 = rect[0];
			int y1 = rect[1];
			int x2 = rect[2];
			int y2 = rect[3];
			if (x2 > x1 && y2 > y1) {
				guiGraphics.fill(x1, y1, x2, y2, COLOR_MARQUEE_FILL);
				guiGraphics.fill(x1, y1, x2, y1 + 1, COLOR_MARQUEE_BORDER);
				guiGraphics.fill(x1, y2 - 1, x2, y2, COLOR_MARQUEE_BORDER);
				guiGraphics.fill(x1, y1, x1 + 1, y2, COLOR_MARQUEE_BORDER);
				guiGraphics.fill(x2 - 1, y1, x2, y2, COLOR_MARQUEE_BORDER);
			}
		}
		// 绘制搜索输入框（EditBox 作为可渲染控件由 Screen 统一绘制 / 接收点击与键盘）
		super.render(guiGraphics, mouseX, mouseY, partialTick);
	}

	private void renderGrid(GuiGraphics guiGraphics, int mouseX, int mouseY, List<PictureLibrary.Entry> entries,
			PictureLibrary.Entry selectedEntry, int cols, int rows) {
		int slotCount = entries.size() + 1;
		final int cellW = this.cellW();
		final int cellH = this.cellH();
		final int innerW = this.innerW();
		final int innerH = this.innerH();
		final int thumbW = Math.max(16, innerW - 8);
		final int thumbH = Math.max(16, innerH - 18);
		final int nameYOffset = 4 + thumbH + 3;
		final int startX = this.gridStartX(cols);
		final int startY = this.gridStartY();
		for (int slot = 0; slot < slotCount; slot++) {
			int row = slot / cols;
			int col = slot % cols;
			if (row < this.scroll || row >= this.scroll + rows) {
				continue;
			}
			int x = startX + col * cellW;
			int y = startY + (row - this.scroll) * cellH;
			boolean hovered = mouseX >= x && mouseX < x + innerW && mouseY >= y && mouseY < y + innerH;

			if (slot == 0) {
				// 第一个位置固定为「+」导入卡片
				guiGraphics.fill(x, y, x + innerW, y + innerH, hovered ? COLOR_HOVER : COLOR_CARD);
				guiGraphics.fill(x, y + innerH - 1, x + innerW, y + innerH, COLOR_SEPARATOR);
				int cx = x + innerW / 2;
				int cy = y + innerH / 2;
				int arm = Math.max(6, Math.min(11, Math.min(innerW, innerH) / 4));
				guiGraphics.fill(cx - arm, cy - 1, cx + arm, cy + 1, 0xFFFFFFFF);
				guiGraphics.fill(cx - 1, cy - arm, cx + 1, cy + arm, 0xFFFFFFFF);
				continue;
			}

			PictureLibrary.Entry entry = entries.get(slot - 1);
			boolean selected = selectedEntry != null && entry.id().equals(selectedEntry.id());
			boolean deleteArmed = this.pendingDeleteIds.contains(entry.id());
			boolean multi = this.multiSelected.contains(entry.id());
			int background = deleteArmed ? COLOR_DELETE_ARMED_BG : hovered ? COLOR_HOVER
					: multi ? COLOR_MULTI_BG : selected ? COLOR_SELECTED_BG : COLOR_CARD;
			guiGraphics.fill(x, y, x + innerW, y + innerH, background);
			guiGraphics.fill(x, y + innerH - 1, x + innerW, y + innerH, COLOR_SEPARATOR);
			if (deleteArmed) {
				guiGraphics.fill(x, y, x + innerW, y + 2, COLOR_DELETE_ARMED);
				guiGraphics.fill(x, y + innerH - 2, x + innerW, y + innerH, COLOR_DELETE_ARMED);
				guiGraphics.fill(x, y, x + 2, y + innerH, COLOR_DELETE_ARMED);
				guiGraphics.fill(x + innerW - 2, y, x + innerW, y + innerH, COLOR_DELETE_ARMED);
			} else if (multi) {
				guiGraphics.fill(x, y, x + innerW, y + 2, COLOR_MULTI);
				guiGraphics.fill(x, y + innerH - 2, x + innerW, y + innerH, COLOR_MULTI);
				guiGraphics.fill(x, y, x + 2, y + innerH, COLOR_MULTI);
				guiGraphics.fill(x + innerW - 2, y, x + innerW, y + innerH, COLOR_MULTI);
			} else if (selected) {
				guiGraphics.fill(x, y, x + innerW, y + 1, COLOR_SELECTED);
				guiGraphics.fill(x, y + innerH - 1, x + innerW, y + innerH, COLOR_SELECTED);
				guiGraphics.fill(x, y, x + 1, y + innerH, COLOR_SELECTED);
				guiGraphics.fill(x + innerW - 1, y, x + innerW, y + innerH, COLOR_SELECTED);
			}

			int thumbX = x + (innerW - thumbW) / 2;
			int thumbY = y + 4;
			guiGraphics.fill(thumbX, thumbY, thumbX + thumbW, thumbY + thumbH, 0xFF000000);
			ResourceLocation thumb = PictureThumbnailCache.get(entry);
			if (thumb != null) {
				guiGraphics.blit(thumb, thumbX, thumbY, thumbW, thumbH,
						0.0F, 0.0F, thumbW, thumbH, thumbW, thumbH);
			}
			if (entry.video()) {
				int badge = Math.min(12, Math.min(thumbW, thumbH));
				guiGraphics.fill(thumbX, thumbY, thumbX + badge, thumbY + badge, 0xB0000000);
				guiGraphics.drawString(this.font, "▶", thumbX + 3, thumbY + 2, 0xFFFFFFFF, false);
			}
			String name = this.font.plainSubstrByWidth(entry.name(), Math.max(8, innerW - 8));
			guiGraphics.drawCenteredString(this.font, name, x + innerW / 2,
					y + nameYOffset, multi ? 0xFFCFEAFF : selected ? 0xFFB8FFD0 : 0xFFFFFFFF);
		}
	}

	private void renderList(GuiGraphics guiGraphics, int mouseX, int mouseY, List<PictureLibrary.Entry> entries,
			PictureLibrary.Entry selectedEntry, int rows) {
		int slotCount = entries.size() + 1;
		final int startX = this.gridLeft();
		final int width = this.gridWidth();
		final int startY = this.rowStartY(rows);
		for (int slot = 0; slot < slotCount; slot++) {
			int row = slot;
			if (row < this.scroll || row >= this.scroll + rows) {
				continue;
			}
			int x = startX;
			int y = startY + (row - this.scroll) * ROW_STEP;
			boolean hovered = mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + ROW_CARD_H;

			if (slot == 0) {
				guiGraphics.fill(x, y, x + width, y + ROW_CARD_H, hovered ? COLOR_HOVER : COLOR_CARD);
				guiGraphics.fill(x, y + ROW_CARD_H - 1, x + width, y + ROW_CARD_H, COLOR_SEPARATOR);
				int cx = x + 14;
				int cy = y + ROW_CARD_H / 2;
				int arm = 5;
				guiGraphics.fill(cx - arm, cy - 1, cx + arm, cy + 1, 0xFFFFFFFF);
				guiGraphics.fill(cx - 1, cy - arm, cx + 1, cy + arm, 0xFFFFFFFF);
				continue;
			}

			PictureLibrary.Entry entry = entries.get(slot - 1);
			boolean selected = selectedEntry != null && entry.id().equals(selectedEntry.id());
			boolean deleteArmed = this.pendingDeleteIds.contains(entry.id());
			boolean multi = this.multiSelected.contains(entry.id());
			int background = deleteArmed ? COLOR_DELETE_ARMED_BG : hovered ? COLOR_HOVER
					: multi ? COLOR_MULTI_BG : selected ? COLOR_SELECTED_BG : COLOR_CARD;
			guiGraphics.fill(x, y, x + width, y + ROW_CARD_H, background);
			guiGraphics.fill(x, y + ROW_CARD_H - 1, x + width, y + ROW_CARD_H, COLOR_SEPARATOR);
			if (deleteArmed) {
				guiGraphics.fill(x, y, x + width, y + 2, COLOR_DELETE_ARMED);
				guiGraphics.fill(x, y + ROW_CARD_H - 2, x + width, y + ROW_CARD_H, COLOR_DELETE_ARMED);
				guiGraphics.fill(x, y, x + 2, y + ROW_CARD_H, COLOR_DELETE_ARMED);
				guiGraphics.fill(x + width - 2, y, x + width, y + ROW_CARD_H, COLOR_DELETE_ARMED);
			} else if (multi) {
				guiGraphics.fill(x, y, x + width, y + 2, COLOR_MULTI);
				guiGraphics.fill(x, y + ROW_CARD_H - 2, x + width, y + ROW_CARD_H, COLOR_MULTI);
				guiGraphics.fill(x, y, x + 2, y + ROW_CARD_H, COLOR_MULTI);
				guiGraphics.fill(x + width - 2, y, x + width, y + ROW_CARD_H, COLOR_MULTI);
			} else if (selected) {
				guiGraphics.fill(x, y, x + width, y + 1, COLOR_SELECTED);
				guiGraphics.fill(x, y + ROW_CARD_H - 1, x + width, y + ROW_CARD_H, COLOR_SELECTED);
				guiGraphics.fill(x, y, x + 1, y + ROW_CARD_H, COLOR_SELECTED);
				guiGraphics.fill(x + width - 1, y, x + width, y + ROW_CARD_H, COLOR_SELECTED);
			}

			int thumbSize = 20;
			int thumbX = x + 4;
			int thumbY = y + (ROW_CARD_H - thumbSize) / 2;
			guiGraphics.fill(thumbX, thumbY, thumbX + thumbSize, thumbY + thumbSize, 0xFF000000);
			ResourceLocation thumb = PictureThumbnailCache.get(entry);
			if (thumb != null) {
				guiGraphics.blit(thumb, thumbX, thumbY, thumbSize, thumbSize,
						0.0F, 0.0F, thumbSize, thumbSize, thumbSize, thumbSize);
			}
			int textY = y + (ROW_CARD_H - 8) / 2;
			int rightReserve = entry.video() ? 16 : 6;
			if (entry.video()) {
				guiGraphics.drawString(this.font, "▶", x + width - 14, textY, 0xFFB0D0FF, false);
			}
			String name = this.font.plainSubstrByWidth(entry.name(),
					Math.max(8, width - 30 - 8 - rightReserve));
			guiGraphics.drawString(this.font, name, x + 30, textY,
					multi ? 0xFFCFEAFF : selected ? 0xFFB8FFD0 : 0xFFFFFFFF, false);
		}
	}

	// ------------------------------------------------------------------ 输入

	/** 搜索框内容变化时立刻更新筛选（每输入 / 删除一个字符都会调用，Responder 不触发时也兜底）。 */
	private void syncSearchFromBox() {
		if (this.searchBox == null) {
			return;
		}
		String value = this.searchBox.getValue();
		if (!value.equals(this.searchText)) {
			this.searchText = value;
			this.scroll = 0;
			this.pendingDeleteIds.clear();
			this.multiSelected.clear();
			this.visibleCache = null;
		}
	}

	// ------------------------------------------------------------------ 框选

	private boolean isInGridArea(double mouseX, double mouseY) {
		return mouseX >= this.gridLeft() && mouseX < this.gridRight()
				&& mouseY >= this.gridTop() && mouseY < this.gridBottom();
	}

	private int[] clampedMarqueeRect() {
		int x1 = (int) Math.floor(Math.min(this.marqueeStartX, this.marqueeEndX));
		int x2 = (int) Math.ceil(Math.max(this.marqueeStartX, this.marqueeEndX));
		int y1 = (int) Math.floor(Math.min(this.marqueeStartY, this.marqueeEndY));
		int y2 = (int) Math.ceil(Math.max(this.marqueeStartY, this.marqueeEndY));
		int minX = this.gridLeft();
		int maxX = Math.max(minX, this.gridRight());
		int minY = this.gridTop();
		int maxY = Math.max(minY, this.gridBottom());
		return new int[] {
				Mth.clamp(x1, minX, maxX), Mth.clamp(y1, minY, maxY),
				Mth.clamp(x2, minX, maxX), Mth.clamp(y2, minY, maxY)
		};
	}

	private static boolean intersects(double ax1, double ay1, double ax2, double ay2,
			double bx1, double by1, double bx2, double by2) {
		return ax1 < bx2 && ax2 > bx1 && ay1 < by2 && ay2 > by1;
	}

	/** 根据当前拖动矩形更新框选中的条目（只框选图库条目，不包含「+」导入卡片）。 */
	private void updateMarqueeSelection() {
		int[] rect = this.clampedMarqueeRect();
		int rx1 = rect[0];
		int ry1 = rect[1];
		int rx2 = rect[2];
		int ry2 = rect[3];
		this.multiSelected.clear();
		if (rx2 <= rx1 || ry2 <= ry1) {
			return;
		}
		List<PictureLibrary.Entry> entries = this.visibleEntries();
		int slotCount = entries.size() + 1;
		int cols = this.columns();
		int rows = this.visibleRows();
		int scrolled = Mth.clamp(this.scroll, 0, this.maxScroll(slotCount, cols, rows));
		if (viewMode == ViewMode.LIST) {
			int startX = this.gridLeft();
			int width = this.gridWidth();
			int startY = this.rowStartY(rows);
			for (int slot = 1; slot < slotCount; slot++) {
				int row = slot;
				if (row < scrolled || row >= scrolled + rows) {
					continue;
				}
				int y = startY + (row - scrolled) * ROW_STEP;
				if (intersects(rx1, ry1, rx2, ry2, startX, y, startX + width, y + ROW_CARD_H)) {
					this.multiSelected.add(entries.get(slot - 1).id());
				}
			}
			return;
		}
		int startX = this.gridStartX(cols);
		int startY = this.gridStartY();
		int cellW = this.cellW();
		int cellH = this.cellH();
		int innerW = this.innerW();
		int innerH = this.innerH();
		for (int slot = 1; slot < slotCount; slot++) {
			int row = slot / cols;
			int col = slot % cols;
			if (row < scrolled || row >= scrolled + rows) {
				continue;
			}
			int x = startX + col * cellW;
			int y = startY + (row - scrolled) * cellH;
			if (intersects(rx1, ry1, rx2, ry2, x, y, x + innerW, y + innerH)) {
				this.multiSelected.add(entries.get(slot - 1).id());
			}
		}
	}

	@Override
	public void tick() {
		super.tick();
		this.syncSearchFromBox();
	}

	@Override
	public boolean charTyped(char codePoint, int modifiers) {
		boolean result = super.charTyped(codePoint, modifiers);
		this.syncSearchFromBox();
		return result;
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		boolean result = super.keyPressed(keyCode, scanCode, modifiers);
		this.syncSearchFromBox();
		return result;
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (button == 0 && this.isOverViewButton(mouseX, mouseY)) {
			this.setFocused(null);
			this.pendingDeleteIds.clear();
			this.multiSelected.clear();
			viewMode = viewMode == ViewMode.GRID ? ViewMode.LIST : ViewMode.GRID;
			this.scroll = 0;
			return true;
		}
		if (button == 0 && this.isOverSortButton(mouseX, mouseY)) {
			this.setFocused(null);
			this.pendingDeleteIds.clear();
			this.multiSelected.clear();
			PictureSorting.toggle();
			this.scroll = 0;
			return true;
		}
		if (button == 0 || button == 1) {
			int slot = this.slotAt(mouseX, mouseY);
			if (slot == 0) {
				this.setFocused(null);
				this.pendingDeleteIds.clear();
				this.multiSelected.clear();
				if (button == 0 && this.minecraft != null) {
					this.minecraft.setScreen(new PictureFileBrowserScreen(this));
					return true;
				}
				return false;
			}
			if (slot > 0) {
				List<PictureLibrary.Entry> entries = this.visibleEntries();
				int index = slot - 1;
				if (index < entries.size()) {
					this.setFocused(null);
					PictureLibrary.Entry entry = entries.get(index);
					if (button == 1) {
						// 框选了多个时右键其中任意一个：第一次框住全部，再次右键删除全部；否则只处理当前这一张
						Set<String> target = new LinkedHashSet<>();
						if (this.multiSelected.contains(entry.id()) && this.multiSelected.size() > 1) {
							target.addAll(this.multiSelected);
						} else {
							this.multiSelected.clear();
							target.add(entry.id());
						}
						if (!target.isEmpty() && target.equals(this.pendingDeleteIds)) {
							this.pendingDeleteIds.clear();
							this.multiSelected.clear();
							PictureClientData.requestDeleteMedias(target);
						} else {
							this.pendingDeleteIds.clear();
							this.pendingDeleteIds.addAll(target);
						}
					} else {
						this.pendingDeleteIds.clear();
						this.multiSelected.clear();
						PictureClientData.select(entry.id());
						this.onClose();
					}
					return true;
				}
			}
			// 在网格空白处按下左键：开始框选
			if (button == 0 && slot == -1 && this.isInGridArea(mouseX, mouseY)) {
				this.setFocused(null);
				this.pendingDeleteIds.clear();
				this.multiSelected.clear();
				this.marqueePressed = true;
				this.marqueeActive = false;
				this.marqueeStartX = mouseX;
				this.marqueeStartY = mouseY;
				this.marqueeEndX = mouseX;
				this.marqueeEndY = mouseY;
				return true;
			}
		}
		if (button == 0) {
			this.pendingDeleteIds.clear();
			this.multiSelected.clear();
		}
		return super.mouseClicked(mouseX, mouseY, button);
	}

	@Override
	public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
		if (this.marqueePressed && button == 0) {
			this.marqueeEndX = mouseX;
			this.marqueeEndY = mouseY;
			if (!this.marqueeActive
					&& (Math.abs(mouseX - this.marqueeStartX) >= 3.0D
							|| Math.abs(mouseY - this.marqueeStartY) >= 3.0D)) {
				this.marqueeActive = true;
			}
			if (this.marqueeActive) {
				this.updateMarqueeSelection();
			}
			return true;
		}
		return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
	}

	@Override
	public boolean mouseReleased(double mouseX, double mouseY, int button) {
		if (this.marqueePressed && button == 0) {
			if (this.marqueeActive) {
				this.marqueeEndX = mouseX;
				this.marqueeEndY = mouseY;
				this.updateMarqueeSelection();
			} else {
				this.multiSelected.clear();
			}
			this.marqueePressed = false;
			this.marqueeActive = false;
			return true;
		}
		return super.mouseReleased(mouseX, mouseY, button);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
		if (verticalAmount != 0.0D) {
			this.pendingDeleteIds.clear();
			this.multiSelected.clear();
			this.scroll -= (int) Math.signum(verticalAmount);
			List<PictureLibrary.Entry> entries = this.visibleEntries();
			int cols = this.columns();
			int rows = this.visibleRows();
			this.scroll = Mth.clamp(this.scroll, 0, this.maxScroll(entries.size() + 1, cols, rows));
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
	}
}