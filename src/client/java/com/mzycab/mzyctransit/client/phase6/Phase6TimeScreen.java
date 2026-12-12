package com.mzycab.mzyctransit.client.phase6;

import com.mzycab.mzyctransit.phase6.Phase6Sequence;
import com.mzycab.mzyctransit.phase6.Phase6Server;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;

/**
 * 人行绿灯时长界面：红绿灯刷子右键手动按钮、或这一组的任意一盏相位 6 灯时打开，
 * 正中间一个输入框，改这一组的人行绿灯时长（秒）。
 *
 * <p>界面拿到的是被右键的位置，先换成“这一组的按钮”，确定后只报这个按钮：服务端按按钮找组，
 * 所以这一组连在一起的灯全部一起改，同一盏灯如果再被别的组连过，别的组一概不动。</p>
 *
 * <p>服务端只保底 3 秒、不设上限，写存档后整表同步。</p>
 */
public class Phase6TimeScreen extends Screen {
	/** 被右键的位置（灯或按钮），只用来查它属于哪一组。 */
	private final BlockPos pos;
	/** 真正要改的那一组：这一组的按钮位置。服务端只按按钮找组，所以只会改这一组。 */
	private final BlockPos target;
	private EditBox field;
	private int seconds;

	public Phase6TimeScreen(BlockPos pos) {
		super(Component.literal("人行红绿灯绿灯时间"));
		this.pos = pos;
		Phase6ClientData.Group group = Phase6ClientData.groupAt(pos);
		// 右键的是灯就换成这一组的按钮，别的组即使也连了这盏灯，一概不动
		this.target = group == null ? pos : group.button();
		int ticks = group == null ? Phase6Sequence.DEFAULT_PED_GREEN_TICKS : group.pedGreenTicks();
		this.seconds = ticks / 20;
	}

	@Override
	protected void init() {
		int centerX = this.width / 2;
		int centerY = this.height / 2;
		// 尺寸与自定义相位界面里的“路口名字”输入框一致（140 × 20）
		this.field = new EditBox(this.font, centerX - 70, centerY - 10, 140, 20, Component.literal("秒"));
		this.field.setMaxLength(6);
		this.field.setFilter(text -> text.isEmpty() || text.chars().allMatch(Character::isDigit));
		this.field.setValue(String.valueOf(this.seconds));
		this.addRenderableWidget(this.field);
		this.setInitialFocus(this.field);
		this.addRenderableWidget(Button.builder(Component.literal("确定"), button -> apply())
				.bounds(centerX - 30, centerY + 22, 60, 20).build());
	}

	private void apply() {
		int value = parse();
		FriendlyByteBuf buf = PacketByteBufs.create();
		// 只报这一组的按钮位置：服务端按“哪一组包含这个位置”找组，按钮只属于自己那一组，
		// 于是同一条线连起来的灯一起改，别的组不动
		buf.writeBlockPos(this.target);
		buf.writeVarInt(value);
		ClientPlayNetworking.send(Phase6Server.SET_TIME_CHANNEL, buf);
		this.onClose();
	}

	private int parse() {
		try {
			int value = Integer.parseInt(this.field.getValue().trim());
			return Math.max(Phase6Sequence.MIN_PED_GREEN_TICKS / 20, value);
		} catch (NumberFormatException exception) {
			return this.seconds;
		}
	}

	@Override
	public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		this.renderBackground(graphics, mouseX, mouseY, partialTick);
		super.render(graphics, mouseX, mouseY, partialTick);
		graphics.drawCenteredString(this.font, this.title, this.width / 2, this.height / 2 - 44, 0xFFFFFFFF);
		if (Phase6ClientData.groupAt(this.pos) == null) {
			graphics.drawCenteredString(this.font, Component.literal("这里还没接进按钮分组"),
					this.width / 2, this.height / 2 - 28, 0xFFFF8080);
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
