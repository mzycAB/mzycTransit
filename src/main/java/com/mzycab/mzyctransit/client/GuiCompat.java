package com.mzycab.mzyctransit.client;

import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiComponent;
import net.minecraft.network.chat.Component;

/**
 * 1.18.2 的界面绘制兼容层。
 *
 * <p>1.20 的 {@code GuiGraphics} 把“画什么”和“画在哪个矩阵上”打包成一个参数；1.18.2 没有这层，
 * 所有绘制方法都要显式传 {@link PoseStack}。界面代码统一经由这里转一手，既省掉到处写
 * {@code GuiComponent.xxx}，也把两处签名差异（带不带阴影、裁剪区的坐标系）收在一个地方。</p>
 */
public final class GuiCompat {
	private GuiCompat() {
	}

	/** 实心矩形，等价于 1.20 的 {@code guiGraphics.fill(x1, y1, x2, y2, color)}。 */
	public static void fillRect(PoseStack poseStack, int x1, int y1, int x2, int y2, int color) {
		GuiComponent.fill(poseStack, x1, y1, x2, y2, color);
	}

	/** 带阴影的文字，等价于 1.20 的 {@code guiGraphics.drawString(font, text, x, y, color, true)}。 */
	public static void drawText(PoseStack poseStack, Font font, String text, int x, int y, int color, boolean shadow) {
		if (shadow) {
			GuiComponent.drawString(poseStack, font, text, x, y, color);
		} else {
			font.draw(poseStack, text, x, y, color);
		}
	}

	public static void drawText(PoseStack poseStack, Font font, String text, int x, int y, int color) {
		GuiComponent.drawString(poseStack, font, text, x, y, color);
	}

	public static void drawText(PoseStack poseStack, Font font, Component text, int x, int y, int color, boolean shadow) {
		if (shadow) {
			GuiComponent.drawString(poseStack, font, text, x, y, color);
		} else {
			font.draw(poseStack, text, x, y, color);
		}
	}

	/**
	 * 裁剪区。1.20 的 {@code GuiGraphics#enableScissor} 收的是界面坐标（左上 / 右下），
	 * 1.18.2 只能直接操作 {@link RenderSystem}，需要自己乘 GUI 缩放并把 y 翻到帧缓冲坐标。
	 */
	public static void enableScissor(int x1, int y1, int x2, int y2) {
		Window window = Minecraft.getInstance().getWindow();
		double scale = window.getGuiScale();
		int scissorX = (int) (x1 * scale);
		int scissorY = (int) (window.getHeight() - y2 * scale);
		int scissorWidth = (int) ((x2 - x1) * scale);
		int scissorHeight = (int) ((y2 - y1) * scale);
		RenderSystem.enableScissor(scissorX, scissorY, Math.max(0, scissorWidth), Math.max(0, scissorHeight));
	}

	public static void disableScissor() {
		RenderSystem.disableScissor();
	}

	/** 居中文字（供不是 Screen 子类的调用方使用）。 */
	public static void drawCenteredStringSafe(PoseStack poseStack, Font font, String text, int x, int y, int color) {
		GuiComponent.drawCenteredString(poseStack, font, text, x, y, color);
	}

	/** 按贴图画矩形区域：1.18.2 没有带 ResourceLocation 的 blit，先绑贴图再用 GuiComponent 画。 */
	public static void drawCenteredStringSafe(PoseStack poseStack, Font font, Component text, int x, int y, int color) {
		GuiComponent.drawCenteredString(poseStack, font, text, x, y, color);
	}

	public static void blitTexture(PoseStack poseStack, net.minecraft.resources.ResourceLocation texture,
			int x, int y, int width, int height, float uOffset, float vOffset, int uWidth, int vHeight,
			int textureWidth, int textureHeight) {
		RenderSystem.setShaderTexture(0, texture);
		RenderSystem.setShader(net.minecraft.client.renderer.GameRenderer::getPositionTexShader);
		RenderSystem.enableBlend();
		GuiComponent.blit(poseStack, x, y, width, height, uOffset, vOffset, uWidth, vHeight, textureWidth, textureHeight);
	}
}