package com.mzycab.mzyctransit.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.level.Level;
import org.mtr.core.data.Data;
import org.mtr.core.data.Platform;
import org.mtr.core.data.Position;
import org.mtr.core.data.Station;

/**
 * 地图上叠的 MTR 车站与站台（和 MTR 仪表板的世界地图画法一致）。
 *
 * <p>只有在装了 MTR 时才会用到这个类：调用点先用 {@code FabricLoader.isModLoaded("mtr")}
 * 判断，没装时这个类根本不会被加载，也就不会因为缺类而崩。</p>
 */
final class MtrMapOverlay {
	private MtrMapOverlay() {
	}

	static void draw(GuiGraphics guiGraphics, Font font, Level level, double scale, double centerX, double centerZ,
			int originX, int originY, int width, int height) {
		// 和路口排序用同一份数据：getInstance() 才是进服就同步、之后每 0.5 秒刷新的那份；
		// getDashboardInstance() 只有 MTR 发更新包时才写，平时是空的（车站会整片画不出来）。
		final Data data = MtrPlatformOrder.clientData();
		if (data == null) {
			return;
		}
		final double originCenterX = originX + width / 2.0D;
		final double originCenterZ = originY + height / 2.0D;

		// 站台：每格一个白点（取它的中心格）
		for (Platform platform : data.platforms) {
			final Position mid = platform.getMidPosition();
			if (mid == null) {
				continue;
			}
			final double x1 = originCenterX + (mid.getX() - centerX) * scale;
			final double z1 = originCenterZ + (mid.getZ() - centerZ) * scale;
			final double x2 = originCenterX + (mid.getX() + 1 - centerX) * scale;
			final double z2 = originCenterZ + (mid.getZ() + 1 - centerZ) * scale;
			fill(guiGraphics, x1, z1, x2, z2, 0xFFFFFFFF, originX, originY, width, height);
		}

		// 车站：半透明色块
		for (Station station : data.stations) {
			if (!station.isValid()) {
				continue;
			}
			final double x1 = originCenterX + (station.getMinX() - centerX) * scale;
			final double z1 = originCenterZ + (station.getMinZ() - centerZ) * scale;
			final double x2 = originCenterX + (station.getMaxX() - centerX) * scale;
			final double z2 = originCenterZ + (station.getMaxZ() - centerZ) * scale;
			fill(guiGraphics, x1, z1, x2, z2, 0x7F000000 | station.getColor(), originX, originY, width, height);
		}

		// 放大到一定程度才写车站名（和 MTR 一样：80 / 较大边长）
		for (Station station : data.stations) {
			// 先按尺寸筛掉，缩得太小时连中心点都不算（省掉一次 Position 分配）
			final long size = Math.max(station.getMaxX() - station.getMinX(), station.getMaxZ() - station.getMinZ());
			if (size <= 0 || scale < 80.0D / size) {
				continue;
			}
			final Position center = station.getCenter();
			if (center == null || !station.isValid()) {
				continue;
			}
			final double x = originCenterX + (center.getX() - centerX) * scale;
			final double z = originCenterZ + (center.getZ() - centerZ) * scale;
			if (x < originX || x > originX + width || z < originY || z > originY + height) {
				continue;
			}
			final String text = station.getName() + "|(" + station.getZone1() + ")";
			guiGraphics.drawCenteredString(font, text, (int) Math.round(x), (int) Math.round(z), 0xFFFFFFFF);
		}
	}

	private static void fill(GuiGraphics guiGraphics, double x1, double z1, double x2, double z2, int argb,
			int originX, int originY, int width, int height) {
		final int left = Math.max(originX, (int) Math.round(x1));
		final int top = Math.max(originY, (int) Math.round(z1));
		final int right = Math.min(originX + width, (int) Math.round(x2));
		final int bottom = Math.min(originY + height, (int) Math.round(z2));
		if (right > left && bottom > top) {
			guiGraphics.fill(left, top, right, bottom, argb);
		}
	}
}
