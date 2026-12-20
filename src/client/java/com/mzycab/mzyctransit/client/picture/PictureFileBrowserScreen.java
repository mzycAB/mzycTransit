package com.mzycab.mzyctransit.client.picture;

import com.mzycab.mzyctransit.picture.PictureNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;

import java.io.File;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 纯 Minecraft 界面的图片 / 视频文件浏览器（替代 AWT JFileChooser / FileDialog，避免 headless 启动器
 * 抛 {@code java.awt.HeadlessException} 崩溃）。
 *
 * <p>风格与图库界面一致：黑边深色面板、居中白标题、目录/文件网格或行列表、右侧 3px 滚动条；
 * 左上角是「桌面 / 下载 / 图片 / 视频 / 主目录」快捷按钮，下一行长地址栏（输入时每个字符实时筛选 /
 * 跳转，回车确认），右上角可切换「缩略图 / 排列」视图与「名字 / 时间」排序；文件夹左键进入，
 * 支持的图片 / 视频文件左键选中后返回图库并开始分块上传；Esc 返回图库。</p>
 */
public class PictureFileBrowserScreen extends Screen {
	private static final int PANEL_MARGIN_X = 10;
	private static final int PANEL_MARGIN_Y = 8;
	private static final int SHORTCUT_W_MAX = 56;
	private static final int SHORTCUT_H = 16;
	private static final int SHORTCUT_GAP = 4;
	private static final int VIEW_BTN_W = 52;
	private static final int SORT_BTN_W = 48;
	private static final int CONTROL_H = 16;
	private static final int ROW_H = 22;
	private static final int ROW_STEP = 24;
	private static final int CELL_GAP = 4;
	private static final int GRID_COLUMNS = 4;
	private static final int GRID_ROWS = 2;
	private static final int MAX_CELL_W = 88;
	private static final int MAX_CELL_H = 84;
	private static final int MIN_CELL_W = 44;
	private static final int MIN_CELL_H = 40;
	private static final int COLOR_DIM = 0x66000000;
	private static final int COLOR_PANEL = 0xF01E222C;
	private static final int COLOR_CARD = 0xFF2A3040;
	private static final int COLOR_HOVER = 0xFF3D6E9C;
	private static final int COLOR_SEPARATOR = 0xFF6E7688;
	private static final int COLOR_SCROLL_TRACK = 0xFF3E4658;
	private static final int COLOR_SCROLL_THUMB = 0xFFC6CCDA;
	private static final int COLOR_FOLDER = 0xFFE8C15A;
	private static final int COLOR_FOLDER_PARENT = 0xFFD9B34E;
	private static final int COLOR_MULTI = 0xFF5BB8FF;
	private static final int COLOR_MULTI_BG = 0xFF244A66;
	private static final int COLOR_MARQUEE_FILL = 0x334FC3F7;
	private static final int COLOR_MARQUEE_BORDER = 0xFF8FD3FF;

	private enum ViewMode {
		GRID, LIST
	}

	private static ViewMode viewMode = ViewMode.GRID;

	private record Entry(File file, boolean directory, boolean parent, boolean pinned, boolean video, String sizeText) {
	}

	private record Shortcut(File dir, Component label, boolean showDrives) {
	}

	private final PictureLibraryScreen parent;
	/** 当前目录扫描出的全部条目（已按当前排序排好）。 */
	private final List<Entry> rawEntries = new ArrayList<>();
	/** 按地址栏实时输入的筛选词过滤后的显示条目（固定项「..」/盘符不参与过滤）。 */
	private final List<Entry> entries = new ArrayList<>();
	private final List<Shortcut> shortcuts = new ArrayList<>();
	private File currentDir;
	/** 为 true 时列出所有硬盘盘符（点击「主目录」按钮进入，不显示主目录内容）。 */
	private boolean showingDrives;
	private int scroll;
	private EditBox addressBox;
	private String filterQuery = "";
	private String lastLiveAddress = "";
	/** 空白处拖动框选出的待导入文件（绝对路径）；点击其中任意一个文件即可一次导入全部。 */
	private final Set<String> selectedFiles = new LinkedHashSet<>();
	private boolean marqueePressed;
	private boolean marqueeActive;
	private double marqueeStartX;
	private double marqueeStartY;
	private double marqueeEndX;
	private double marqueeEndY;

	public PictureFileBrowserScreen(PictureLibraryScreen parent) {
		super(Component.translatable("screen.mzyctransit.picture_library.import"));
		this.parent = parent;
		this.currentDir = defaultDirectory();
		buildShortcuts();
	}

	@Override
	protected void init() {
		super.init();
		this.addressBox = new EditBox(this.font, this.addressX(), this.addressY(), this.addressW(), CONTROL_H,
				Component.empty());
		this.addressBox.setMaxLength(512);
		this.addressBox.setHint(Component.translatable("screen.mzyctransit.picture_browser.address_hint"));
		this.addRenderableWidget(this.addressBox);
		this.filterQuery = "";
		this.refresh();
	}

	private static File defaultDirectory() {
		String home = System.getProperty("user.home");
		if (home != null) {
			File homeDir = new File(home);
			File desktop = new File(homeDir, "Desktop");
			if (desktop.isDirectory()) {
				return desktop;
			}
			if (homeDir.isDirectory()) {
				return homeDir;
			}
		}
		File[] roots = File.listRoots();
		if (roots != null && roots.length > 0) {
			return roots[0];
		}
		return new File(".").getAbsoluteFile();
	}

	private void buildShortcuts() {
		this.shortcuts.clear();
		String home = System.getProperty("user.home");
		if (home != null) {
			File homeDir = new File(home);
			addShortcut(new File(homeDir, "Desktop"), "screen.mzyctransit.picture_browser.desktop");
			addShortcut(new File(homeDir, "Downloads"), "screen.mzyctransit.picture_browser.downloads");
			addShortcut(new File(homeDir, "Pictures"), "screen.mzyctransit.picture_browser.pictures");
			addShortcut(new File(homeDir, "Videos"), "screen.mzyctransit.picture_browser.videos");
		}
		// 「主目录」按钮改为列出所有硬盘盘符，而不是进入用户主目录内容
		this.shortcuts.add(new Shortcut(null, Component.translatable("screen.mzyctransit.picture_browser.home"), true));
	}

	private void addShortcut(File dir, String key) {
		if (dir != null && dir.isDirectory()) {
			this.shortcuts.add(new Shortcut(dir, Component.translatable(key), false));
		}
	}

	/** 重新扫描当前目录、应用筛选并同步地址栏（进入目录 / 快捷按钮 / 刷新时使用）。 */
	private void refresh() {
		this.scanCurrentDir();
		this.applyEntryFilter();
		this.updateAddressBar();
	}

	/** 扫描当前目录并按当前排序方式生成 rawEntries；不修改筛选词与地址栏。 */
	private void scanCurrentDir() {
		this.rawEntries.clear();
		if (this.showingDrives) {
			// 「主目录」按钮：列出这台电脑上的所有硬盘盘符
			File[] roots = File.listRoots();
			if (roots != null) {
				for (File root : roots) {
					if (root != null && root.isDirectory()) {
						this.rawEntries.add(new Entry(root, true, false, true, false, ""));
					}
				}
			}
			return;
		}
		if (this.currentDir == null || !this.currentDir.isDirectory()) {
			return;
		}
		File parentFile = this.currentDir.getParentFile();
		if (parentFile != null) {
			this.rawEntries.add(new Entry(parentFile, true, true, true, false, ""));
		} else {
			// 磁盘根目录：列出所有盘符方便切换（Windows 下 C:\ -> D:\ 等）
			File[] roots = File.listRoots();
			if (roots != null) {
				for (File root : roots) {
					if (root != null && !root.equals(this.currentDir) && root.isDirectory()) {
						this.rawEntries.add(new Entry(root, true, false, true, false, ""));
					}
				}
			}
		}
		File[] children;
		try {
			children = this.currentDir.listFiles();
		} catch (SecurityException e) {
			children = null;
		}
		if (children == null) {
			return;
		}
		List<File> dirs = new ArrayList<>();
		List<Entry> files = new ArrayList<>();
		for (File child : children) {
			String name = child.getName();
			if (name.startsWith(".")) {
				continue;
			}
			if (child.isDirectory()) {
				dirs.add(child);
			} else if (child.isFile()) {
				String ext = extensionOf(name);
				if (PictureNetworking.isSupportedExtension(ext)) {
					// 文件大小 / 视频标记在列目录时算好，避免渲染每帧重复 File.length() 与字符串格式化
					files.add(new Entry(child, false, false, false, PictureNetworking.isVideoExtension(ext),
							formatSize(child.length())));
				}
			}
		}
		Comparator<File> comparator = fileComparator();
		dirs.sort(comparator);
		files.sort((a, b) -> comparator.compare(a.file(), b.file()));
		for (File dir : dirs) {
			this.rawEntries.add(new Entry(dir, true, false, false, false, ""));
		}
		this.rawEntries.addAll(files);
	}

	private static Comparator<File> fileComparator() {
		if (PictureSorting.mode() == PictureSorting.Mode.TIME) {
			return (a, b) -> {
				int cmp = Long.compare(b.lastModified(), a.lastModified());
				if (cmp != 0) {
					return cmp;
				}
				return String.CASE_INSENSITIVE_ORDER.compare(a.getName(), b.getName());
			};
		}
		return (a, b) -> String.CASE_INSENSITIVE_ORDER.compare(a.getName(), b.getName());
	}

	/** 按 filterQuery 过滤 rawEntries 生成 entries；固定项（上级目录 / 盘符）始终保留。 */
	private void applyEntryFilter() {
		this.entries.clear();
		this.selectedFiles.clear();
		String query = this.filterQuery == null ? "" : this.filterQuery.toLowerCase(Locale.ROOT);
		for (Entry entry : this.rawEntries) {
			if (entry.pinned() || query.isEmpty()
					|| entry.file().getName().toLowerCase(Locale.ROOT).contains(query)) {
				this.entries.add(entry);
			}
		}
		this.scroll = 0;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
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

	private int sortButtonX() {
		return this.panelX() + this.panelW() - 12 - SORT_BTN_W;
	}

	private int sortButtonY() {
		return this.panelY() + 22;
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

	/** 快捷按钮宽度：放得下时 56，窗口较窄时自动收缩，保证 5 个按钮不压到右上角视图 / 排序按钮。 */
	private int shortcutW() {
		int count = Math.max(1, this.shortcuts.size());
		int available = this.viewButtonX() - 6 - (this.panelX() + 10);
		int width = (available - (count - 1) * SHORTCUT_GAP) / count;
		return Mth.clamp(width, 32, SHORTCUT_W_MAX);
	}

	private int shortcutX(int index) {
		return this.panelX() + 10 + index * (this.shortcutW() + SHORTCUT_GAP);
	}

	private int shortcutY() {
		return this.panelY() + 22;
	}

	private int addressX() {
		return this.panelX() + 10;
	}

	private int addressY() {
		return this.shortcutY() + SHORTCUT_H + 4;
	}

	private int addressW() {
		return Math.max(40, this.panelX() + this.panelW() - 12 - this.addressX());
	}

	private int listTop() {
		return this.addressY() + CONTROL_H + 8;
	}

	private int listBottom() {
		return this.panelY() + this.panelH() - 8;
	}

	private int listLeft() {
		return this.panelX() + 10;
	}

	private int scrollTrackX() {
		return this.panelX() + this.panelW() - 9;
	}

	private int listRight() {
		return this.scrollTrackX() - 4;
	}

	private int columns() {
		return viewMode == ViewMode.GRID ? GRID_COLUMNS : 1;
	}

	private int visibleRows() {
		if (viewMode == ViewMode.GRID) {
			return GRID_ROWS;
		}
		return Math.max(1, (this.listBottom() - this.listTop() + 2) / ROW_STEP);
	}

	private int cellW() {
		int available = Math.max(1, this.listRight() - this.listLeft() + CELL_GAP);
		return Math.max(MIN_CELL_W, Math.min(MAX_CELL_W, available / GRID_COLUMNS));
	}

	private int cellH() {
		int available = Math.max(1, this.listBottom() - this.listTop() + CELL_GAP);
		return Math.max(MIN_CELL_H, Math.min(MAX_CELL_H, available / GRID_ROWS));
	}

	private int innerW() {
		return Math.max(1, this.cellW() - CELL_GAP);
	}

	private int innerH() {
		return Math.max(1, this.cellH() - CELL_GAP);
	}

	private int gridStartX(int cols) {
		int blockWidth = cols * this.cellW() - CELL_GAP;
		int available = this.listRight() - this.listLeft();
		return this.listLeft() + Math.max(0, (available - blockWidth) / 2);
	}

	private int gridStartY() {
		int blockHeight = GRID_ROWS * this.cellH() - CELL_GAP;
		int available = this.listBottom() - this.listTop();
		return this.listTop() + Math.max(0, (available - blockHeight) / 2);
	}

	private int maxScroll() {
		int cols = this.columns();
		int rows = this.visibleRows();
		int totalRows = (this.entries.size() + cols - 1) / cols;
		return Math.max(0, totalRows - rows);
	}

	/** 鼠标位置对应的显示条目下标；不在任何条目卡片上返回 -1。 */
	private int entryAt(double mouseX, double mouseY) {
		int cols = this.columns();
		int rows = this.visibleRows();
		int scrolled = Mth.clamp(this.scroll, 0, this.maxScroll());
		if (viewMode == ViewMode.GRID) {
			int startX = this.gridStartX(cols);
			int startY = this.gridStartY();
			int cellW = this.cellW();
			int cellH = this.cellH();
			int innerW = this.innerW();
			int innerH = this.innerH();
			if (mouseX < startX || mouseY < startY) {
				return -1;
			}
			int col = (int) Math.floor((mouseX - startX) / cellW);
			int rowOnScreen = (int) Math.floor((mouseY - startY) / cellH);
			if (col < 0 || col >= cols || rowOnScreen < 0 || rowOnScreen >= rows) {
				return -1;
			}
			int cardX = startX + col * cellW;
			int cardY = startY + rowOnScreen * cellH;
			if (mouseX >= cardX + innerW || mouseY >= cardY + innerH) {
				return -1;
			}
			int index = (rowOnScreen + scrolled) * cols + col;
			return index >= 0 && index < this.entries.size() ? index : -1;
		}
		if (mouseX < this.listLeft() || mouseX >= this.listRight() || mouseY < this.listTop()) {
			return -1;
		}
		int rowOnScreen = (int) Math.floor((mouseY - this.listTop()) / ROW_STEP);
		if (rowOnScreen < 0 || rowOnScreen >= rows || mouseY >= this.listTop() + rowOnScreen * ROW_STEP + ROW_H) {
			return -1;
		}
		int index = rowOnScreen + scrolled;
		return index >= 0 && index < this.entries.size() ? index : -1;
	}

	// ------------------------------------------------------------------ 地址栏 / 路径

	private void updateAddressBar() {
		if (this.addressBox != null) {
			String path = this.showingDrives || this.currentDir == null ? "" : this.currentDir.getAbsolutePath();
			this.addressBox.setValue(path);
			this.lastLiveAddress = path;
		}
	}

	private String cleanPathText(String raw) {
		String text = raw == null ? "" : raw.trim();
		if (text.length() >= 2 && text.startsWith("\"") && text.endsWith("\"")) {
			text = text.substring(1, text.length() - 1).trim();
		}
		if (text.startsWith("~")) {
			String home = System.getProperty("user.home");
			if (home != null) {
				text = home + text.substring(1);
			}
		}
		// Windows 盘符 "C:" 补成根路径 "C:\"，方便直接跳转
		if (text.length() == 2 && text.charAt(1) == ':' && Character.isLetter(text.charAt(0))) {
			text = text + "\\";
		}
		return text;
	}

	private File resolvePath(String text) {
		if (text == null || text.isEmpty()) {
			return null;
		}
		File target = new File(text);
		if (!target.isAbsolute()) {
			if (this.currentDir == null) {
				return null;
			}
			target = new File(this.currentDir, text);
		}
		return target;
	}

	private void syncLiveAddress() {
		if (this.addressBox == null || !this.addressBox.isFocused()) {
			return;
		}
		String value = this.addressBox.getValue();
		if (value.equals(this.lastLiveAddress)) {
			return;
		}
		this.lastLiveAddress = value;
		this.applyLiveAddress(value);
	}

	/**
	 * 地址栏实时响应：每输入一个字符就立即处理——完整路径是已存在目录时直接跳转；带分隔符时把上级目录
	 * 切过去并把末段当作当前目录的筛选词；否则在当前目录里按输入内容筛选名称（不区分大小写）。
	 * 实时处理期间不改写地址栏文字，保留用户正在输入的内容，回车后回车确认并规范化为完整路径。
	 */
	private void applyLiveAddress(String raw) {
		String text = this.cleanPathText(raw);
		this.filterQuery = "";
		if (text.isEmpty()) {
			this.applyEntryFilter();
			return;
		}
		File direct = this.resolvePath(text);
		if (direct != null && direct.isDirectory()) {
			File abs = direct.getAbsoluteFile();
			this.showingDrives = false;
			if (this.currentDir == null || !this.currentDir.equals(abs)) {
				this.currentDir = abs;
				this.scanCurrentDir();
			}
			this.filterQuery = "";
			this.applyEntryFilter();
			return;
		}
		int sep = Math.max(text.lastIndexOf('/'), text.lastIndexOf('\\'));
		if (sep >= 0) {
			String parentText = text.substring(0, sep);
			if (parentText.isEmpty()) {
				parentText = text.substring(0, sep + 1);
			} else if (parentText.length() == 2 && parentText.charAt(1) == ':'
					&& Character.isLetter(parentText.charAt(0))) {
				parentText = parentText + "\\";
			}
			File parent = this.resolvePath(parentText);
			if (parent != null && parent.isDirectory()) {
				File abs = parent.getAbsoluteFile();
				this.showingDrives = false;
				if (this.currentDir == null || !this.currentDir.equals(abs)) {
					this.currentDir = abs;
					this.scanCurrentDir();
				}
				this.filterQuery = text.substring(sep + 1).toLowerCase(Locale.ROOT);
				this.applyEntryFilter();
				return;
			}
		}
		// 既不是目录也不是「目录 + 末段」：把输入内容当作筛选词提示匹配项
		this.filterQuery = text.toLowerCase(Locale.ROOT);
		this.applyEntryFilter();
	}

	private void applyAddress() {
		if (this.addressBox == null) {
			return;
		}
		String text = this.cleanPathText(this.addressBox.getValue());
		File target = this.resolvePath(text);
		if (target != null && target.isDirectory()) {
			this.setFocused(null);
			this.showingDrives = false;
			this.currentDir = target.getAbsoluteFile();
			this.filterQuery = "";
			this.refresh();
		} else if (target != null && target.isFile()) {
			File parent = target.getAbsoluteFile().getParentFile();
			if (parent != null && parent.isDirectory()) {
				this.setFocused(null);
				this.showingDrives = false;
				this.currentDir = parent;
				this.filterQuery = "";
				this.refresh();
			} else {
				this.refresh();
			}
		} else {
			// 无效路径：恢复为当前目录
			this.refresh();
		}
	}

	// ------------------------------------------------------------------ 绘制

	private void drawControlButton(GuiGraphics guiGraphics, int x, int y, int width, Component label,
			boolean hovered) {
		guiGraphics.fill(x, y, x + width, y + CONTROL_H, hovered ? COLOR_HOVER : COLOR_CARD);
		guiGraphics.fill(x, y + CONTROL_H - 1, x + width, y + CONTROL_H, COLOR_SEPARATOR);
		guiGraphics.drawCenteredString(this.font, label, x + width / 2, y + 4, 0xFFFFFFFF);
	}

	@Override
	public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
		this.syncLiveAddress();
		guiGraphics.fill(0, 0, this.width, this.height, COLOR_DIM);
		final int px = this.panelX();
		final int py = this.panelY();
		final int pw = this.panelW();
		final int ph = this.panelH();
		guiGraphics.fill(px - 2, py - 2, px + pw + 2, py + ph + 2, 0xFF000000);
		guiGraphics.fill(px, py, px + pw, py + ph, COLOR_PANEL);
		guiGraphics.drawCenteredString(this.font, this.title, this.width / 2, py + 6, 0xFFFFFFFF);

		// 第一行左侧快捷目录按钮（桌面 / 下载 / 图片 / 视频 / 主目录）
		int shortcutW = this.shortcutW();
		for (int i = 0; i < this.shortcuts.size(); i++) {
			Shortcut shortcut = this.shortcuts.get(i);
			int sx = this.shortcutX(i);
			int sy = this.shortcutY();
			boolean hovered = mouseX >= sx && mouseX < sx + shortcutW
					&& mouseY >= sy && mouseY < sy + SHORTCUT_H;
			guiGraphics.fill(sx, sy, sx + shortcutW, sy + SHORTCUT_H, hovered ? COLOR_HOVER : COLOR_CARD);
			guiGraphics.fill(sx, sy + SHORTCUT_H - 1, sx + shortcutW, sy + SHORTCUT_H, COLOR_SEPARATOR);
			guiGraphics.drawCenteredString(this.font, shortcut.label(), sx + shortcutW / 2, sy + 4, 0xFFFFFFFF);
		}

		// 第一行右侧：视图切换（缩略图 / 排列）+ 排序（名字 / 时间）
		Component viewLabel = Component.translatable(viewMode == ViewMode.GRID
				? "screen.mzyctransit.picture_browser.view_grid"
				: "screen.mzyctransit.picture_browser.view_list");
		this.drawControlButton(guiGraphics, this.viewButtonX(), this.viewButtonY(), VIEW_BTN_W, viewLabel,
				this.isOverViewButton(mouseX, mouseY));
		Component sortLabel = Component.translatable(PictureSorting.mode() == PictureSorting.Mode.NAME
				? "screen.mzyctransit.picture_library.sort_name"
				: "screen.mzyctransit.picture_library.sort_time");
		this.drawControlButton(guiGraphics, this.sortButtonX(), this.sortButtonY(), SORT_BTN_W, sortLabel,
				this.isOverSortButton(mouseX, mouseY));

		// 第二行：长地址栏（EditBox 由 Screen 统一绘制 / 接收点击与键盘）
		int cols = this.columns();
		int rows = this.visibleRows();
		int maxScroll = this.maxScroll();
		this.scroll = Mth.clamp(this.scroll, 0, maxScroll);
		if (viewMode == ViewMode.GRID) {
			this.renderGrid(guiGraphics, mouseX, mouseY, cols, rows);
		} else {
			this.renderList(guiGraphics, mouseX, mouseY, rows);
		}

		if (maxScroll > 0) {
			int trackX = this.scrollTrackX();
			int trackY = this.listTop();
			int trackH = Math.max(1, this.listBottom() - this.listTop());
			guiGraphics.fill(trackX, trackY, trackX + 3, trackY + trackH, COLOR_SCROLL_TRACK);
			int totalRows = (this.entries.size() + cols - 1) / cols;
			int thumbH = Math.min(trackH, Math.max(16, trackH * rows / Math.max(1, totalRows)));
			int thumbY = trackY + (trackH - thumbH) * this.scroll / maxScroll;
			guiGraphics.fill(trackX, thumbY, trackX + 3, thumbY + thumbH, COLOR_SCROLL_THUMB);
		}
		// 绘制框选矩形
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
		super.render(guiGraphics, mouseX, mouseY, partialTick);
	}

	private void renderGrid(GuiGraphics guiGraphics, int mouseX, int mouseY, int cols, int rows) {
		final int scrolled = Mth.clamp(this.scroll, 0, this.maxScroll());
		final int cellW = this.cellW();
		final int cellH = this.cellH();
		final int innerW = this.innerW();
		final int innerH = this.innerH();
		final int thumbW = Math.max(16, innerW - 8);
		final int thumbH = Math.max(16, innerH - 18);
		final int nameYOffset = 4 + thumbH + 3;
		final int startX = this.gridStartX(cols);
		final int startY = this.gridStartY();
		int first = scrolled * cols;
		int last = Math.min(this.entries.size(), (scrolled + rows) * cols);
		for (int i = first; i < last; i++) {
			int row = i / cols;
			int col = i % cols;
			int x = startX + col * cellW;
			int y = startY + (row - scrolled) * cellH;
			boolean hovered = mouseX >= x && mouseX < x + innerW && mouseY >= y && mouseY < y + innerH;
			Entry entry = this.entries.get(i);
			boolean multi = !entry.directory() && this.selectedFiles.contains(entryKey(entry));
			guiGraphics.fill(x, y, x + innerW, y + innerH,
					hovered ? COLOR_HOVER : multi ? COLOR_MULTI_BG : COLOR_CARD);
			guiGraphics.fill(x, y + innerH - 1, x + innerW, y + innerH, COLOR_SEPARATOR);
			if (multi) {
				guiGraphics.fill(x, y, x + innerW, y + 2, COLOR_MULTI);
				guiGraphics.fill(x, y + innerH - 2, x + innerW, y + innerH, COLOR_MULTI);
				guiGraphics.fill(x, y, x + 2, y + innerH, COLOR_MULTI);
				guiGraphics.fill(x + innerW - 2, y, x + innerW, y + innerH, COLOR_MULTI);
			}

			if (entry.directory()) {
				// 文件夹图标居中在缩略图区域
				int folderW = Math.min(30, Math.max(16, thumbW - 12));
				int folderH = Math.max(12, folderW * 3 / 4);
				int fx = x + (innerW - folderW) / 2;
				int fy = y + 4 + Math.max(0, (thumbH - folderH) / 2);
				int folderColor = entry.parent() ? COLOR_FOLDER_PARENT : COLOR_FOLDER;
				guiGraphics.fill(fx, fy - 3, fx + folderW * 2 / 5, fy, folderColor);
				guiGraphics.fill(fx, fy, fx + folderW, fy + folderH, folderColor);
			} else {
				int thumbX = x + (innerW - thumbW) / 2;
				int thumbY = y + 4;
				guiGraphics.fill(thumbX, thumbY, thumbX + thumbW, thumbY + thumbH, 0xFF000000);
				ResourceLocation thumb = PictureFileThumbnailCache.get(entry.file(), entry.video());
				if (thumb != null) {
					guiGraphics.blit(thumb, thumbX, thumbY, thumbW, thumbH,
							0.0F, 0.0F, thumbW, thumbH, thumbW, thumbH);
				} else if (entry.video()) {
					guiGraphics.drawCenteredString(this.font, "▶", thumbX + thumbW / 2, thumbY + thumbH / 2 - 4,
							0xFFB0D0FF);
				} else {
					int icon = Math.min(20, Math.min(thumbW, thumbH) / 2);
					int ix = thumbX + (thumbW - icon) / 2;
					int iy = thumbY + (thumbH - icon) / 2;
					guiGraphics.fill(ix, iy, ix + icon, iy + icon, 0xFFEECC66);
				}
				if (entry.video()) {
					int badge = Math.min(12, Math.min(thumbW, thumbH));
					guiGraphics.fill(thumbX, thumbY, thumbX + badge, thumbY + badge, 0xB0000000);
					guiGraphics.drawString(this.font, "▶", thumbX + 3, thumbY + 2, 0xFFFFFFFF, false);
				}
			}
			String name = displayName(entry);
			guiGraphics.drawCenteredString(this.font,
					this.font.plainSubstrByWidth(name, Math.max(8, innerW - 8)),
					x + innerW / 2, y + nameYOffset, multi ? 0xFFCFEAFF : 0xFFFFFFFF);
		}
	}

	private void renderList(GuiGraphics guiGraphics, int mouseX, int mouseY, int rows) {
		int rowWidth = this.listRight() - this.listLeft();
		for (int i = this.scroll; i < Math.min(this.entries.size(), this.scroll + rows); i++) {
			Entry entry = this.entries.get(i);
			int rowOnScreen = i - this.scroll;
			int x = this.listLeft();
			int y = this.listTop() + rowOnScreen * ROW_STEP;
			boolean hovered = mouseX >= x && mouseX < x + rowWidth && mouseY >= y && mouseY < y + ROW_H;
			boolean multi = !entry.directory() && this.selectedFiles.contains(entryKey(entry));
			guiGraphics.fill(x, y, x + rowWidth, y + ROW_H,
					hovered ? COLOR_HOVER : multi ? COLOR_MULTI_BG : COLOR_CARD);
			guiGraphics.fill(x, y + ROW_H - 1, x + rowWidth, y + ROW_H, COLOR_SEPARATOR);
			if (multi) {
				guiGraphics.fill(x, y, x + rowWidth, y + 2, COLOR_MULTI);
				guiGraphics.fill(x, y + ROW_H - 2, x + rowWidth, y + ROW_H, COLOR_MULTI);
				guiGraphics.fill(x, y, x + 2, y + ROW_H, COLOR_MULTI);
				guiGraphics.fill(x + rowWidth - 2, y, x + rowWidth, y + ROW_H, COLOR_MULTI);
			}

			String name = displayName(entry);
			if (entry.directory()) {
				int ix = x + 9;
				int iy = y + 5;
				int folderColor = 0xFFE8C15A;
				guiGraphics.fill(ix, iy, ix + 7, iy + 2, folderColor);
				guiGraphics.fill(ix, iy + 2, ix + 13, iy + 13, folderColor);
				guiGraphics.drawString(this.font,
						this.font.plainSubstrByWidth(name, Math.max(10, rowWidth - 40)),
						x + 28, y + 7, 0xFFFFFFFF, false);
			} else {
				boolean video = entry.video();
				int ix = x + 9;
				int iy = y + 4;
				guiGraphics.fill(ix + 1, iy, ix + 11, iy + 14, video ? 0xFF5A7FC4 : 0xFF7FB86A);
				if (video) {
					guiGraphics.drawString(this.font, "▶", ix + 2, iy + 3, 0xFFFFFFFF, false);
				} else {
					guiGraphics.fill(ix + 3, iy + 4, ix + 9, iy + 10, 0xE6FFFFFF);
				}
				String sizeText = entry.sizeText();
				int sizeX = x + rowWidth - 10 - this.font.width(sizeText);
				guiGraphics.drawString(this.font, sizeText, sizeX, y + 7, 0xFFC6CCDA, false);
				int nameMax = Math.max(10, sizeX - (x + 28) - 8);
				guiGraphics.drawString(this.font,
						this.font.plainSubstrByWidth(name, nameMax),
						x + 28, y + 7, multi ? 0xFFCFEAFF : 0xFFFFFFFF, false);
			}
		}
	}

	private static String extensionOf(String name) {
		int dot = name.lastIndexOf('.');
		return dot > 0 && dot < name.length() - 1 ? name.substring(dot + 1).toLowerCase(Locale.ROOT) : "";
	}

	private static String formatSize(long bytes) {
		if (bytes < 1024L) {
			return bytes + " B";
		}
		double kb = bytes / 1024.0D;
		if (kb < 1024.0D) {
			return String.format(Locale.ROOT, "%.1f KB", kb);
		}
		return String.format(Locale.ROOT, "%.1f MB", kb / 1024.0D);
	}

	private static String displayName(Entry entry) {
		if (entry.parent()) {
			return "..";
		}
		if (entry.directory() && entry.file().getParentFile() == null) {
			// 磁盘根目录（如 C:\）的 getName() 可能为空，直接显示完整盘符路径
			return entry.file().getPath();
		}
		return entry.file().getName();
	}

	private void navigateTo(File dir) {
		if (dir != null && dir.isDirectory()) {
			this.showingDrives = false;
			this.currentDir = dir;
			this.filterQuery = "";
			this.refresh();
		}
	}

	private void showDrives() {
		this.showingDrives = true;
		this.currentDir = null;
		this.filterQuery = "";
		this.refresh();
	}

	// ------------------------------------------------------------------ 框选 / 多选导入

	private static String entryKey(Entry entry) {
		return entry.file().getAbsolutePath();
	}

	private boolean isInListArea(double mouseX, double mouseY) {
		return mouseX >= this.listLeft() && mouseX < this.listRight()
				&& mouseY >= this.listTop() && mouseY < this.listBottom();
	}

	private int[] clampedMarqueeRect() {
		int x1 = (int) Math.floor(Math.min(this.marqueeStartX, this.marqueeEndX));
		int x2 = (int) Math.ceil(Math.max(this.marqueeStartX, this.marqueeEndX));
		int y1 = (int) Math.floor(Math.min(this.marqueeStartY, this.marqueeEndY));
		int y2 = (int) Math.ceil(Math.max(this.marqueeStartY, this.marqueeEndY));
		int minX = this.listLeft();
		int maxX = Math.max(minX, this.listRight());
		int minY = this.listTop();
		int maxY = Math.max(minY, this.listBottom());
		return new int[] {
				Mth.clamp(x1, minX, maxX), Mth.clamp(y1, minY, maxY),
				Mth.clamp(x2, minX, maxX), Mth.clamp(y2, minY, maxY)
		};
	}

	private static boolean intersects(double ax1, double ay1, double ax2, double ay2,
			double bx1, double by1, double bx2, double by2) {
		return ax1 < bx2 && ax2 > bx1 && ay1 < by2 && ay2 > by1;
	}

	/** 根据当前拖动矩形更新框选中的媒体文件（文件夹 / 上级目录 / 盘符不参与框选）。 */
	private void updateMarqueeSelection() {
		int[] rect = this.clampedMarqueeRect();
		int rx1 = rect[0];
		int ry1 = rect[1];
		int rx2 = rect[2];
		int ry2 = rect[3];
		this.selectedFiles.clear();
		if (rx2 <= rx1 || ry2 <= ry1) {
			return;
		}
		int cols = this.columns();
		int rows = this.visibleRows();
		int scrolled = Mth.clamp(this.scroll, 0, this.maxScroll());
		if (viewMode == ViewMode.LIST) {
			int x = this.listLeft();
			int width = this.listRight() - this.listLeft();
			for (int i = scrolled; i < Math.min(this.entries.size(), scrolled + rows); i++) {
				Entry entry = this.entries.get(i);
				if (entry.directory()) {
					continue;
				}
				int y = this.listTop() + (i - scrolled) * ROW_STEP;
				if (intersects(rx1, ry1, rx2, ry2, x, y, x + width, y + ROW_H)) {
					this.selectedFiles.add(entryKey(entry));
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
		int first = scrolled * cols;
		int last = Math.min(this.entries.size(), (scrolled + rows) * cols);
		for (int i = first; i < last; i++) {
			Entry entry = this.entries.get(i);
			if (entry.directory()) {
				continue;
			}
			int row = i / cols;
			int col = i % cols;
			int x = startX + col * cellW;
			int y = startY + (row - scrolled) * cellH;
			if (intersects(rx1, ry1, rx2, ry2, x, y, x + innerW, y + innerH)) {
				this.selectedFiles.add(entryKey(entry));
			}
		}
	}

	private void uploadSelected(Entry clicked) {
		List<File> files = new ArrayList<>();
		if (this.selectedFiles.contains(entryKey(clicked))) {
			for (Entry entry : this.entries) {
				if (!entry.directory() && this.selectedFiles.contains(entryKey(entry))) {
					files.add(entry.file());
				}
			}
		}
		if (files.isEmpty()) {
			files.add(clicked.file());
		}
		this.selectedFiles.clear();
		if (this.minecraft != null) {
			this.minecraft.setScreen(this.parent);
		}
		PictureUploadClient.uploadFiles(files);
	}

	// ------------------------------------------------------------------ 输入

	@Override
	public void tick() {
		super.tick();
		this.syncLiveAddress();
	}

	@Override
	public boolean charTyped(char codePoint, int modifiers) {
		boolean result = super.charTyped(codePoint, modifiers);
		this.syncLiveAddress();
		return result;
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if (this.addressBox != null && this.addressBox.isFocused()
				&& (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER)) {
			this.applyAddress();
			return true;
		}
		boolean result = super.keyPressed(keyCode, scanCode, modifiers);
		this.syncLiveAddress();
		return result;
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (button == 0) {
			if (this.isOverViewButton(mouseX, mouseY)) {
				this.setFocused(null);
				this.selectedFiles.clear();
				viewMode = viewMode == ViewMode.GRID ? ViewMode.LIST : ViewMode.GRID;
				this.scroll = 0;
				return true;
			}
			if (this.isOverSortButton(mouseX, mouseY)) {
				this.setFocused(null);
				this.filterQuery = "";
				PictureSorting.toggle();
				this.scanCurrentDir();
				this.applyEntryFilter();
				this.updateAddressBar();
				return true;
			}
			for (int i = 0; i < this.shortcuts.size(); i++) {
				int sx = this.shortcutX(i);
				int sy = this.shortcutY();
				int sw = this.shortcutW();
				if (mouseX >= sx && mouseX < sx + sw && mouseY >= sy && mouseY < sy + SHORTCUT_H) {
					this.setFocused(null);
					Shortcut shortcut = this.shortcuts.get(i);
					if (shortcut.showDrives()) {
						this.showDrives();
					} else {
						this.navigateTo(shortcut.dir());
					}
					return true;
				}
			}
			int index = this.entryAt(mouseX, mouseY);
			if (index >= 0) {
				this.setFocused(null);
				Entry entry = this.entries.get(index);
				if (entry.directory()) {
					if (entry.file().isDirectory()) {
						this.navigateTo(entry.file());
					}
					return true;
				}
				if (PictureUploadClient.isBusy()) {
					if (this.minecraft != null && this.minecraft.player != null) {
						this.minecraft.player.displayClientMessage(
								Component.translatable("message.mzyctransit.picture.busy"), true);
					}
					return true;
				}
				// 框选多个文件后，点击其中任意一个即按顺序导入全部选中文件；未框选时保持单击导入单个
				this.uploadSelected(entry);
				return true;
			}
			// 在列表 / 网格空白处按下左键：开始框选
			if (index == -1 && this.isInListArea(mouseX, mouseY)) {
				this.setFocused(null);
				this.selectedFiles.clear();
				this.marqueePressed = true;
				this.marqueeActive = false;
				this.marqueeStartX = mouseX;
				this.marqueeStartY = mouseY;
				this.marqueeEndX = mouseX;
				this.marqueeEndY = mouseY;
				return true;
			}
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
				this.selectedFiles.clear();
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
			this.selectedFiles.clear();
			this.scroll -= (int) Math.signum(verticalAmount);
			this.scroll = Mth.clamp(this.scroll, 0, this.maxScroll());
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
	}

	@Override
	public void removed() {
		super.removed();
		PictureFileThumbnailCache.clearAll();
	}

	@Override
	public void onClose() {
		if (this.minecraft != null) {
			this.minecraft.setScreen(this.parent);
		} else {
			Minecraft.getInstance().setScreen(this.parent);
		}
	}
}