package com.mzycab.mzyctransit.picture;

import net.minecraft.world.inventory.tooltip.TooltipComponent;

/**
 * 图片黏贴器 / 删除器物品提示里「长按 Shift 1 秒」下方的进度条占位组件（客户端负责绘制）。
 * 与 mzycBetterMTR 的 {@code PsdHoverTooltipComponent} 同一套做法：主源码集只放标记，
 * 客户端用 {@code TooltipComponentCallback} 映射成带实时进度的进度条。
 */
public final class PictureHoverTooltipComponent implements TooltipComponent {
}