package com.mzycab.mzyctransit.client;

import com.mzycab.mzyctransit.MzycTransit;
import com.mzycab.mzyctransit.block.RightTurnControlSignBlock;
import com.mzycab.mzyctransit.block.RightTurnControlWideSignBlock;
import com.mzycab.mzyctransit.block.TrafficLightC3Block;
import com.mzycab.mzyctransit.block.TrafficLightPlan;
import com.mzycab.mzyctransit.block.TrafficLightPlanBlock;
import com.mzycab.mzyctransit.block.TrafficLightR2PlanBlock;
import com.mzycab.mzyctransit.block.entity.RightTurnControlSignBlockEntity;
import com.mzycab.mzyctransit.block.entity.TrafficLightDisplayBlockEntity;
import com.mzycab.mzyctransit.net.RawPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

/**
 * 屏蔽红绿灯界面：石斧右键运作中的红绿灯（相位 1..7）时打开，
 * 仿照相位选择界面的“中间一排按钮”，每个灯面各封各的。
 *
 * <p>普通红绿灯（含横向 / 黄色 / 相位 6 / 常亮）从左到右五枚按钮：
 * 红灯 / 黄灯 / 绿灯 / 红色数字 / 绿色数字。</p>
 *
 * <p>人行红绿灯只有三枚按钮：红灯 / 绿灯 / 黄色数字。这里同样叫红灯、绿灯；
 * 黄色数字是<b>人行绿灯的读秒</b>，归绿数字位。</p>
 *
 * <p>按钮里的图案跟着这盏灯的功能走：直行画直行箭头（圆圈样式画圆环、电车样式画竖条）、
 * 左转 / 右转 / 掉头各画对应箭头，人行灯画圆圈；数字按钮画两枚七段数码字。</p>
 *
 * <p>点一下按钮就把该灯面封掉（按钮四个角用白线对角连起来，一眼能看出被封），再点一下解除；
 * 可以同时封多个。灯镜和数字互不牵连：只封红灯时红灯不亮、红数字照常读秒。</p>
 *
 * <p>只有运作中的灯（相位 1..7）才会打开这个界面；关着的灯与空白全能块不弹。
 * <b>右转控制牌</b>也用这个界面：只有一枚白色圆圈按钮，封上之后牌子上的字就不再发光。</p>
 */
public class BanLightScreen extends Screen {
	/** 按钮里画什么：灯面图案（箭头 / 圆环 / 竖条，人行灯就是圆圈） / 88 数字。 */
	private enum Icon {
		LAMP, DIGITS
	}

	/** 按钮尺寸与间距跟「创建红绿灯」界面里那一排完全一致（26 像素、间隔 14）。 */
	private static final int TILE = 26;
	private static final int GAP = 14;
	private static final int FRAME_COLOUR = 0xFFB4B4B4;
	private static final int HOVER_COLOUR = 0x33FFFFFF;
	private static final int BANNED_COLOUR = 0xFFFFFFFF;
	private static final int LABEL_COLOUR = 0xFFD0D0D0;

	private static final int RED_COLOUR = 0xFFFF4A4A;
	private static final int YELLOW_COLOUR = 0xFFFFC21E;
	private static final int GREEN_COLOUR = 0xFF35D04A;

	/** 右转控制牌只有一整块“字”，和红灯位共用 1 号位（掩码只用到 0/1）。 */
	private static final int SIGN_BAN_BIT = 1;
	/** 右转控制牌那一枚白色圆圈按钮的颜色。 */
	private static final int SIGN_COLOUR = 0xFFFFFFFF;

	private final BlockPos pos;
	private Block block;
	private TrafficLightPlan.Function function = TrafficLightPlan.Function.STRAIGHT;
	private TrafficLightPlan.StraightStyle style = TrafficLightPlan.StraightStyle.CIRCLE;
	private boolean pedestrian;
	/** 目标是右转控制牌（竖牌 / 横牌）时，只有一枚圆圈按钮。 */
	private boolean sign;
	private int mask;

	/** 输入框尺寸与「红绿灯刷子」界面（相位 6 的时长设置）里那只完全一致。 */
	private static final int FIELD_WIDTH = 140;
	private static final int FIELD_HEIGHT = 20;
	/** 输入框贴左上角时的边距，上沿让开标题那一行。 */
	private static final int FIELD_MARGIN = 6;
	private static final int FIELD_TOP = 18;
	/** 输入框与说明文字之间的间距。 */
	private static final int FIELD_LABEL_GAP = 6;
	/** 输入框左侧的说明文字（输入框本身不再带提示文字）。 */
	private static final Component OFFSET_LABEL = Component.literal("偏移时间（秒）");

	/** 初始时间偏移输入框：只对“按相位表自走”的灯显示，右转牌 / 相位 6 / 常亮灯没有这回事。 */
	private EditBox offsetField;
	/** 当前显示（尚未提交）的偏移秒数。 */
	private int offsetSeconds;
	/** 打开界面时读到的偏移，用来判“关界面要不要发一次包”。 */
	private int offsetOnOpen;

	private final List<Tile> tiles = new ArrayList<>();

	public BanLightScreen(BlockPos pos) {
		super(Component.literal("封禁相位"));
		this.pos = pos;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	protected void init() {
		this.readTarget();
		this.tiles.clear();
		List<TileSpec> specs = new ArrayList<>();
		if (this.sign) {
			// 右转控制牌：只有一枚白色圆圈按钮（就是“直行-圆圈”那枚），封上就是字不再发光
			specs.add(new TileSpec(SIGN_BAN_BIT, "右转控制牌", Icon.LAMP, SIGN_COLOUR));
		} else if (this.pedestrian) {
			specs.add(new TileSpec(TrafficLightC3Block.BAN_RED, "红灯", Icon.LAMP, RED_COLOUR));
			specs.add(new TileSpec(TrafficLightC3Block.BAN_GREEN, "绿灯", Icon.LAMP, GREEN_COLOUR));
			specs.add(new TileSpec(TrafficLightC3Block.BAN_GREEN_DIGIT, "黄色数字", Icon.DIGITS,
					YELLOW_COLOUR));
		} else {
			specs.add(new TileSpec(TrafficLightC3Block.BAN_RED, "红灯", Icon.LAMP, RED_COLOUR));
			specs.add(new TileSpec(TrafficLightC3Block.BAN_YELLOW, "黄灯", Icon.LAMP, YELLOW_COLOUR));
			specs.add(new TileSpec(TrafficLightC3Block.BAN_GREEN, "绿灯", Icon.LAMP, GREEN_COLOUR));
			specs.add(new TileSpec(TrafficLightC3Block.BAN_RED_DIGIT, "红色数字", Icon.DIGITS,
					RED_COLOUR));
			specs.add(new TileSpec(TrafficLightC3Block.BAN_GREEN_DIGIT, "绿色数字", Icon.DIGITS,
					GREEN_COLOUR));
		}
		int total = TILE * specs.size() + GAP * (specs.size() - 1);
		int left = (this.width - total) / 2;
		int top = this.height / 2 - TILE / 2;
		for (int index = 0; index < specs.size(); index++) {
			this.tiles.add(new Tile(left + index * (TILE + GAP), top, specs.get(index)));
		}

		// 初始时间偏移输入框：贴在界面**左上角**，尺寸与「红绿灯刷子」界面的输入框一致；
		// 灯类目标框一直在（相位 6 / 常亮灯的框灰掉、不可输入，补一句“仅相位 1–5”），
		// 右转控制牌不是灯，不摆这颗框。
		// 说明文字画在框右侧（见 render），框本身不带提示 / 占位文字，鼠标悬停也不弹字。
		this.offsetField = null;
		if (this.block != null && !this.sign) {
			EditBox field = new EditBox(this.font, FIELD_MARGIN, FIELD_TOP,
					FIELD_WIDTH, FIELD_HEIGHT, OFFSET_LABEL);
			field.setMaxLength(3);
			field.setFilter(text -> text.matches("\\d*"));
			field.setValue(Integer.toString(this.offsetSeconds));
			field.setResponder(text -> this.offsetSeconds = text.isEmpty() ? 0
					: Math.min(TrafficLightDisplayBlockEntity.MAX_OFFSET_SECONDS, Integer.parseInt(text)));
			this.offsetField = field;
			this.addRenderableWidget(field);
			// 点开界面就能直接敲数字（不用先点一下框）。
			// 只有按相位表自走的灯（相位 1–5 的车道灯与人行灯）真的吃这个值：
			// 相位 6 的时间轴由按钮触发、常亮灯不走时钟，填了服务端也不会用，但框照样可输入。
			this.setInitialFocus(field);
		}
	}

	/** 读客户端已知的目标方块：功能 / 样式决定按钮画什么，掩码决定哪些已经封了。 */
	private void readTarget() {
		if (this.minecraft == null || this.minecraft.level == null) {
			return;
		}
		BlockState state = this.minecraft.level.getBlockState(this.pos);
		this.block = state.getBlock();
		this.sign = false;
		this.mask = 0;
		this.offsetSeconds = 0;
		this.offsetOnOpen = 0;
		BlockEntity blockEntity = this.minecraft.level.getBlockEntity(this.pos);
		if (this.block instanceof RightTurnControlSignBlock || this.block instanceof RightTurnControlWideSignBlock) {
			// 右转控制牌：屏蔽状态存在自己的方块实体里，只有“牌面字亮 / 不亮”两面
			this.sign = true;
			this.function = TrafficLightPlan.Function.STRAIGHT;
			this.style = TrafficLightPlan.StraightStyle.CIRCLE;
			this.mask = blockEntity instanceof RightTurnControlSignBlockEntity signEntity
					&& signEntity.banned() ? SIGN_BAN_BIT : 0;
			return;
		}
		if (blockEntity instanceof TrafficLightDisplayBlockEntity display) {
			this.mask = display.bannedMask();
			this.offsetSeconds = display.offsetSeconds();
			this.offsetOnOpen = this.offsetSeconds;
		}
		if (state.getBlock() instanceof TrafficLightR2PlanBlock) {
			this.pedestrian = true;
			this.function = TrafficLightPlan.Function.STRAIGHT;
			this.style = TrafficLightPlan.StraightStyle.CIRCLE;
		} else if (state.getBlock() instanceof TrafficLightPlanBlock plan) {
			this.function = plan.function();
			this.style = plan.straightStyle();
		}
	}

	@Override
	public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		super.render(graphics, mouseX, mouseY, partialTick);
		// 输入框右侧的说明文字：跟着输入框实际位置走，左端与输入框右侧留 6px。
		if (this.offsetField != null) {
			int labelX = this.offsetField.getX() + FIELD_WIDTH + FIELD_LABEL_GAP;
			int labelY = this.offsetField.getY() + (FIELD_HEIGHT - 8) / 2;
			graphics.drawString(this.font, OFFSET_LABEL, labelX, labelY, LABEL_COLOUR, false);
		}
		graphics.drawCenteredString(this.font, this.title, this.width / 2, 12, 0xFFFFFFFF);
		if (this.block != null) {
			// 输入框占着左上角这一条，方块名往下让一行，免得压在框上
			graphics.drawCenteredString(this.font, this.block.getName(), this.width / 2,
					this.offsetField != null ? 42 : 26, LABEL_COLOUR);
		}

		Tile hovered = null;
		for (Tile tile : this.tiles) {
			boolean banned = (this.mask & tile.spec.bit) != 0;
			int x = tile.x;
			int y = tile.y;
			graphics.fill(x, y, x + TILE, y + TILE, 0x66101010);
			outline(graphics, x, y, TILE, TILE, banned ? BANNED_COLOUR : FRAME_COLOUR);
			if (tile.contains(mouseX, mouseY)) {
				graphics.fill(x + 1, y + 1, x + TILE - 1, y + TILE - 1, HOVER_COLOUR);
				hovered = tile;
			}
			drawFaceIcon(graphics, tile.spec, x, y);
			if (banned) {
				// 被封：四个角用白线对角连起来，线宽与边框的两倍一致
				crossDiagonals(graphics, x, y, TILE, BANNED_COLOUR);
			}
		}

		if (hovered != null) {
			graphics.renderTooltip(this.font, Component.literal("封禁" + hovered.spec.name), mouseX, mouseY);
		}
	}

	/** 画灯面按钮里的图案：数字画 88，其余按功能与直行样式画箭头 / 圆环 / 竖条。 */
	private void drawFaceIcon(GuiGraphics graphics, TileSpec spec, int x, int y) {
		String[] sprite = switch (spec.icon) {
			case DIGITS -> DIGITS_88;
			case LAMP -> functionSprite();
		};
		int spriteWidth = sprite[0].length();
		int spriteHeight = sprite.length;
		drawSprite(graphics, sprite, x + (TILE - spriteWidth) / 2, y + (TILE - spriteHeight) / 2,
				1, spec.colour);
	}

	private String[] functionSprite() {
		return switch (this.function) {
			case LEFT -> BIG_LEFT;
			case RIGHT -> MIRROR_LEFT;
			case UTURN -> BIG_UTURN;
			case STRAIGHT -> switch (this.style) {
				case CIRCLE -> RING;
				case TRAM -> TRAM_BAR;
				default -> STRAIGHT_ARROW;
			};
		};
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (button == 0) {
			for (Tile tile : this.tiles) {
				if (tile.contains(mouseX, mouseY)) {
					this.mask ^= tile.spec.bit;
					sendMask();
					this.minecraft.getSoundManager().play(
							SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 1.0F));
					return true;
				}
			}
		}
		return super.mouseClicked(mouseX, mouseY, button);
	}

	private void sendMask() {
		FriendlyByteBuf buf = PacketByteBufs.create();
		buf.writeBlockPos(this.pos);
		buf.writeVarInt(this.mask);
		ClientPlayNetworking.send(RawPayload.of(MzycTransit.BAN_LIGHT_CHANNEL, buf));
	}

	/** 回车提交：把输入框里的秒数发给服务端。 */
	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if (keyCode == 257 && this.offsetField != null) {
			this.offsetField.setFocused(false);
			this.sendOffset();
			return true;
		}
		return super.keyPressed(keyCode, scanCode, modifiers);
	}

	/** 关界面时补一次提交：输入完直接按 ESC 也不会白填。 */
	@Override
	public void onClose() {
		this.sendOffset();
		super.onClose();
	}

	private void sendOffset() {
		if (this.offsetField == null || this.offsetSeconds == this.offsetOnOpen) {
			return;
		}
		this.offsetOnOpen = this.offsetSeconds;
		FriendlyByteBuf buf = PacketByteBufs.create();
		buf.writeBlockPos(this.pos);
		buf.writeVarInt(this.offsetSeconds);
		ClientPlayNetworking.send(RawPayload.of(MzycTransit.LIGHT_OFFSET_CHANNEL, buf));
		this.minecraft.getSoundManager().play(
				SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 1.0F));
	}

	private record TileSpec(int bit, String name, Icon icon, int colour) {
	}

	private record Tile(int x, int y, TileSpec spec) {
		boolean contains(double mouseX, double mouseY) {
			return mouseX >= this.x && mouseX < this.x + TILE
					&& mouseY >= this.y && mouseY < this.y + TILE;
		}
	}

	// ---------------------------------------------------------------- 像素图案

	/** 左转箭头（21×21）：箭头在左、柄向右。 */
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

	/** 掉头箭头（21×21）：右柄一路直到底，左侧折两次回头向下。 */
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

	/** 直行箭头：左转箭头顺时针转 90°，笔画粗细天然一致。 */
	private static final String[] STRAIGHT_ARROW = rotateCW(BIG_LEFT);
	private static final String[] MIRROR_LEFT = mirrorX(BIG_LEFT);
	private static final String[] RING = ring(21, 9.5D, 7.6D);
	/** 电车直行：一条居中的竖条。 */
	private static final String[] TRAM_BAR = bar(21, 4, 17, 9, 12);

	/**
	 * 人行灯的红 / 绿按钮：人形图案有 25 行，26 像素的按钮里一行余量都留不出来（不缩放就只能
	 * 顶到边框上），所以和「创建红绿灯」界面一样按圆圈画，靠颜色区分红绿灯。
	 */

	/** 两枚七段数码“88”（17×13）：红 / 绿 / 黄数字按钮的图案。 */
	private static final String[] DIGITS_88 = digits88();

	private static String[] digits88() {
		int width = 17;
		int height = 13;
		char[][] grid = new char[height][width];
		for (int row = 0; row < height; row++) {
			for (int column = 0; column < width; column++) {
				grid[row][column] = '.';
			}
		}
		sevenSegment(grid, 0);
		sevenSegment(grid, 10);
		String[] sprite = new String[height];
		for (int row = 0; row < height; row++) {
			sprite[row] = new String(grid[row]);
		}
		return sprite;
	}

	/** 在 grid 的 (offsetX, 0) 处画一枚 7×13 的“8”。 */
	private static void sevenSegment(char[][] grid, int offsetX) {
		for (int column = 1; column <= 5; column++) {
			grid[0][offsetX + column] = '#';
			grid[6][offsetX + column] = '#';
			grid[12][offsetX + column] = '#';
		}
		for (int row = 1; row <= 5; row++) {
			grid[row][offsetX] = '#';
			grid[row][offsetX + 6] = '#';
		}
		for (int row = 7; row <= 11; row++) {
			grid[row][offsetX] = '#';
			grid[row][offsetX + 6] = '#';
		}
	}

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

	private static void drawSprite(GuiGraphics graphics, String[] sprite, int originX, int originY, int scale,
			int colour) {
		for (int row = 0; row < sprite.length; row++) {
			String pixels = sprite[row];
			for (int column = 0; column < pixels.length(); column++) {
				if (pixels.charAt(column) == '#') {
					graphics.fill(originX + column * scale, originY + row * scale,
							originX + (column + 1) * scale, originY + (row + 1) * scale, colour);
				}
			}
		}
	}

	private static void outline(GuiGraphics graphics, int x, int y, int width, int height, int colour) {
		graphics.fill(x, y, x + width, y + 1, colour);
		graphics.fill(x, y + height - 1, x + width, y + height, colour);
		graphics.fill(x, y, x + 1, y + height, colour);
		graphics.fill(x + width - 1, y, x + width, y + height, colour);
	}

	/** 两条对角线，线宽 2 像素，端点落在按钮四个角上。 */
	private static void crossDiagonals(GuiGraphics graphics, int x, int y, int size, int colour) {
		for (int i = 0; i < size - 1; i++) {
			int leftX = x + i;
			int rightX = x + size - 2 - i;
			graphics.fill(leftX, y + i, Math.min(leftX + 2, x + size), y + i + 2, colour);
			graphics.fill(rightX, y + i, Math.min(rightX + 2, x + size), y + i + 2, colour);
		}
	}
}
