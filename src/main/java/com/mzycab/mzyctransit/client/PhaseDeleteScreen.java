package com.mzycab.mzyctransit.client;

import net.minecraft.client.Minecraft;
import com.mojang.blaze3d.vertex.PoseStack;
import static com.mzycab.mzyctransit.client.GuiCompat.*;
import static com.mzycab.mzyctransit.client.ButtonCompat.builder;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.TranslatableComponent;
import net.minecraft.network.chat.TextComponent;

/**
 * 删除路口的确认框：和 MTR 仪表板的删除确认完全一样的布局 ——
 * 标题居中在屏幕中心上方 34 像素，下面并排两个 100 宽的按钮。
 */
public class PhaseDeleteScreen extends Screen {
	private static final int BUTTON_WIDTH = 100;
	private static final int BUTTON_HALF_PADDING = 10;

	private final Screen parent;
	private final Runnable onDelete;
	private final String name;

	public PhaseDeleteScreen(Screen parent, String name, Runnable onDelete) {
		super(new TextComponent("删除"));
		this.parent = parent;
		this.name = name;
		this.onDelete = onDelete;
	}

	@Override
	protected void init() {
		this.addRenderableWidget(builder(new TranslatableComponent("gui.yes"), button -> {
			if (this.onDelete != null) {
				this.onDelete.run();
			}
			this.close();
		}).bounds(this.width / 2 - BUTTON_WIDTH - BUTTON_HALF_PADDING, this.height / 2, BUTTON_WIDTH, 20).build());
		this.addRenderableWidget(builder(new TranslatableComponent("gui.no"), button -> this.close())
				.bounds(this.width / 2 + BUTTON_HALF_PADDING, this.height / 2, BUTTON_WIDTH, 20).build());
	}

	@Override
	public void render(PoseStack poseStack, int mouseX, int mouseY, float partialTick) {
		super.render(poseStack, mouseX, mouseY, partialTick);
		drawCenteredStringSafe(poseStack, this.font,  "确定要删除 " + this.name + " 吗？", this.width / 2,
				this.height / 2 - 40 + 6, 0xFFFFFFFF);
	}

	private void close() {
		Minecraft.getInstance().setScreen(this.parent);
	}

	@Override
	public void onClose() {
		this.close();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
