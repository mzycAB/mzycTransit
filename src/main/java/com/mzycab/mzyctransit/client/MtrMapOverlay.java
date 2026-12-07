package com.mzycab.mzyctransit.client;

import com.mojang.blaze3d.vertex.PoseStack;
import mtr.client.ClientData;
import mtr.data.Platform;
import mtr.data.Station;
import net.minecraft.client.gui.Font;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

import static com.mzycab.mzyctransit.client.GuiCompat.drawCenteredStringSafe;
import static com.mzycab.mzyctransit.client.GuiCompat.fillRect;

/**
 * 地图上叠的 MTR 车站与站台（和 MTR 3.2.2 自带地图画法一致）。
 *
 * <p>MTR 3.2.2 的数据直接放在 {@code mtr.client.ClientData} 的静态集合里（没有 4.x 的
 * {@code org.mtr.core.data.Data} 那一层）：站台是 {@code SavedRailBase}，用
 * {@link Platform#getMidPos()} 取中心格；车站是 {@code AreaBase}，用两个角点
 * {@code corner1/corner2} 的 Tuple 描述矩形。</p>
 *
 * <p>只有在装了 MTR 时才会用到这个类：调用点先用 {@code ModList.isLoaded("mtr")} 判断，
 * 没装时这个类根本不会被加载，也就不会因为缺类而崩。</p>
 */
final class MtrMapOverlay {
	private MtrMapOverlay() {
	}

	static void draw(PoseStack poseStack, Font font, Level level, double scale, double centerX, double centerZ,
			int originX, int originY, int width, int height) {
		final double originCenterX = originX + width / 2.0D;
		final double originCenterZ = originY + height / 2.0D;

		// 站台：每格一个白点（取它的中心格）
		for (Platform platform : ClientData.PLATFORMS) {
			final BlockPos mid = platform.getMidPos();
			if (mid == null) {
				continue;
			}
			final double x1 = originCenterX + (mid.getX() - centerX) * scale;
			final double z1 = originCenterZ + (mid.getZ() - centerZ) * scale;
			final double x2 = originCenterX + (mid.getX() + 1 - centerX) * scale;
			final double z2 = originCenterZ + (mid.getZ() + 1 - centerZ) * scale;
			fill(poseStack, x1, z1, x2, z2, 0xFFFFFFFF, originX, originY, width, height);
		}

		// 车站：半透明色块
		for (Station station : ClientData.STATIONS) {
			if (station.corner1 == null || station.corner2 == null) {
				continue;
			}
			final int minX = Math.min(station.corner1.getA(), station.corner2.getA());
			final int minZ = Math.min(station.corner1.getB(), station.corner2.getB());
			final int maxX = Math.max(station.corner1.getA(), station.corner2.getA());
			final int maxZ = Math.max(station.corner1.getB(), station.corner2.getB());
			final double x1 = originCenterX + (minX - centerX) * scale;
			final double z1 = originCenterZ + (minZ - centerZ) * scale;
			final double x2 = originCenterX + (maxX - centerX) * scale;
			final double z2 = originCenterZ + (maxZ - centerZ) * scale;
			fill(poseStack, x1, z1, x2, z2, 0x7F000000 | (station.color & 0xFFFFFF), originX, originY, width, height);
		}

		// 放大到一定程度才写车站名（和 MTR 一样：80 / 较大边长）
		for (Station station : ClientData.STATIONS) {
			if (station.corner1 == null || station.corner2 == null) {
				continue;
			}
			final int minX = Math.min(station.corner1.getA(), station.corner2.getA());
			final int minZ = Math.min(station.corner1.getB(), station.corner2.getB());
			final int maxX = Math.max(station.corner1.getA(), station.corner2.getA());
			final int maxZ = Math.max(station.corner1.getB(), station.corner2.getB());
			final BlockPos center = station.getCenter();
			if (center == null) {
				continue;
			}
			final long size = Math.max(maxX - minX, maxZ - minZ);
			if (size <= 0 || scale < 80.0D / size) {
				continue;
			}
			final double x = originCenterX + (center.getX() - centerX) * scale;
			final double z = originCenterZ + (center.getZ() - centerZ) * scale;
			if (x < originX || x > originX + width || z < originY || z > originY + height) {
				continue;
			}
			final String text = station.name + "|(" + station.zone + ")";
			drawCenteredStringSafe(poseStack, font, text, (int) Math.round(x), (int) Math.round(z), 0xFFFFFFFF);
		}
	}

	private static void fill(PoseStack poseStack, double x1, double z1, double x2, double z2, int argb,
			int originX, int originY, int width, int height) {
		final int left = Math.max(originX, (int) Math.round(x1));
		final int top = Math.max(originY, (int) Math.round(z1));
		final int right = Math.min(originX + width, (int) Math.round(x2));
		final int bottom = Math.min(originY + height, (int) Math.round(z2));
		if (right > left && bottom > top) {
			fillRect(poseStack, left, top, right, bottom, argb);
		}
	}
}
