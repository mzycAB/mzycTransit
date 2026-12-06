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
 * 红绿灯刷子界面：正中间一个输入框，改这一组相位 6 灯的人行绿灯时长（秒）。
 *
 * <p>刷子点到哪一盏相位 6 的灯、或这一组的按钮都行，同组的灯会自动一起改，因为时长存在“按钮分组”上。
 * 确定后把秒数发给服务端，服务端只保底 3 秒、不设上限，再写存档并整表同步。</p>
 */
public class Phase6TimeScreen extends Screen {
	private final BlockPos pos;
	private EditBox field;
	private int seconds;

	public Phase6TimeScreen(BlockPos pos) {
		super(Component.literal("人行红绿灯绿灯时间"));
		this.pos = pos;
		Phase6ClientData.Group group = Phase6ClientData.groupAt(pos);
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
		buf.writeBlockPos(this.pos);
		buf.writeVarInt(value);
		ClientPlayNetworking.send(com.mzycab.mzyctransit.net.RawPayload.of(Phase6Server.SET_TIME_CHANNEL, buf));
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
