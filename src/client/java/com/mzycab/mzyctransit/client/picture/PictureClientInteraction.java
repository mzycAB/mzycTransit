package com.mzycab.mzyctransit.client.picture;

import com.mzycab.mzyctransit.MzycTransit;
import com.mzycab.mzyctransit.picture.PictureHoverTooltipComponent;
import com.mzycab.mzyctransit.picture.PictureLibrary;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.client.rendering.v1.TooltipComponentCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.Slot;

/**
 * 客户端交互：
 * <ul>
 *   <li>鼠标悬浮在图片黏贴器 / 删除器上按住 Shift 满 1 秒 → 打开图片 / 视频库界面；</li>
 *   <li>物品提示里显示当前选中的媒体名字与操作说明；</li>
 *   <li>物品提示「长按 Shift」那行下面画实时进度条。</li>
 * </ul>
 *
 * <p>进度条与计时方式学自 mzycBetterMTR 的 {@code PsdCurveHover}（1.43.1204）：
 * 用毫秒时钟计算 0→1 的进度，槽位变化 / 移开 / 松开 Shift 立即归零；
 * 提示条用 {@link PictureHoverTooltipComponent} 占位、客户端回调绘制：
 * 96×5、黑色外框 + 0xFF3A3A3A 底槽 + 0xFF2BD46A 绿色进度。</p>
 */
public final class PictureClientInteraction {
	/** 长按满 1 秒进入图库。 */
	private static final long HOLD_MS = 1000L;

	private static long startMs = 0L;
	private static float progress = 0.0F;
	private static Slot lastSlot;

	private PictureClientInteraction() {
	}

	public static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(PictureClientInteraction::tick);
		TooltipComponentCallback.EVENT.register(component ->
				component instanceof PictureHoverTooltipComponent ? new HoverBarTooltip() : null);
		ItemTooltipCallback.EVENT.register((stack, tooltipFlag, lines) -> {
			boolean paster = stack.is(MzycTransit.PICTURE_PASTER);
			boolean eraser = stack.is(MzycTransit.PICTURE_ERASER);
			if (!paster && !eraser) {
				return;
			}
			// 物品描述已精简：只保留蓝色（选中媒体名字，若有）+ 白色「长按shift编辑」+ 下方进度条
			PictureLibrary.Entry selected = PictureClientData.selectedEntry();
			if (selected != null) {
				lines.add(Component.literal(selected.name()).withStyle(ChatFormatting.AQUA));
			}
			// Shift 提示放在最后一行，下面紧接着就是进度条占位组件
			lines.add(Component.translatable(paster
					? "item.mzyctransit.picture_paster.tooltip"
					: "item.mzyctransit.picture_eraser.tooltip").withStyle(ChatFormatting.WHITE));
		});
	}

	private static void tick(Minecraft minecraft) {
		Screen screen = minecraft.screen;
		boolean active = false;
		Slot slot = null;
		if (screen instanceof AbstractContainerScreen<?> container) {
			slot = container.hoveredSlot;
			if (slot != null && slot.hasItem()
					&& (slot.getItem().is(MzycTransit.PICTURE_PASTER)
							|| slot.getItem().is(MzycTransit.PICTURE_ERASER))) {
				active = true;
			}
		}
		if (!active) {
			startMs = 0L;
			progress = 0.0F;
			lastSlot = null;
			return;
		}
		if (lastSlot != slot) {
			lastSlot = slot;
			startMs = 0L;
			progress = 0.0F;
		}
		if (!Screen.hasShiftDown()) {
			startMs = 0L;
			progress = 0.0F;
			return;
		}
		long now = System.currentTimeMillis();
		if (startMs == 0L) {
			startMs = now;
			progress = 0.0F;
			return;
		}
		progress = Math.min(1.0F, (now - startMs) / (float) HOLD_MS);
		if (progress >= 1.0F) {
			startMs = 0L;
			progress = 0.0F;
			PictureLibraryScreen.open();
		}
	}

	/** 物品提示「长按 Shift」下方的进度条（随悬停 & Shift 实时推进）。 */
	private static final class HoverBarTooltip implements ClientTooltipComponent {
		private static final int W = 96;
		private static final int H = 5;

		@Override
		public int getHeight() {
			return H + 5;
		}

		@Override
		public int getWidth(Font font) {
			return W;
		}

		@Override
		public void renderImage(Font font, int x, int y, GuiGraphics guiGraphics) {
			final int by = y + 2;
			// 外框 + 底槽 + 绿色进度（与 mzycBetterMTR 同一套颜色与尺寸）
			guiGraphics.fill(x - 1, by - 1, x + W + 1, by + H + 1, 0xFF000000);
			guiGraphics.fill(x, by, x + W, by + H, 0xFF3A3A3A);
			final int fill = Math.max(0, Math.min(W, (int) (W * progress)));
			if (fill > 0) {
				guiGraphics.fill(x, by, x + fill, by + H, 0xFF2BD46A);
			}
		}
	}
}