package com.mzycab.mzyctransit.client.picture;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mzycab.mzyctransit.block.ConcreteSheetBlock;
import com.mzycab.mzyctransit.picture.PictureLibrary;
import com.mzycab.mzyctransit.picture.PictureRecord;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 把贴在混凝土片墙上的图片 / 视频画在墙的彩色正面（sheet 薄片靠里的那一面）上。
 *
 * <p>绘制时机与相位连线一致：{@code WorldRenderEvents.AFTER_TRANSLUCENT}，此时
 * {@code context.matrixStack()} 停在相机旋转层，顶点用单位矩阵并把世界坐标减去相机位置，
 * 由 LevelRenderer 统一提交。贴图走 {@link RenderType#entityTranslucent(ResourceLocation)}
 * （支持透明 PNG、半透明混合），光照取全亮，夜里也看得清画面。</p>
 *
 * <p>按格绘制：只有仍然存在且朝向一致的混凝土片格子才出画面，所以 L 形 / 缺角的连通片墙
 * 也能正确裁切，不会悬空多出一块；同一面墙内各格 UV 连续，矩形墙看起来就是一整张图。</p>
 */
public final class PictureWallRenderer {
	private static final double PLANE_OFFSET = 0.01D;
	private static final int OVERLAY_U = OverlayTexture.NO_OVERLAY & 0xFFFF;
	private static final int OVERLAY_V = (OverlayTexture.NO_OVERLAY >> 16) & 0xFFFF;

	private PictureWallRenderer() {
	}

	public static void init() {
		WorldRenderEvents.AFTER_TRANSLUCENT.register(PictureWallRenderer::render);
	}

	public static void onRecordsChanged() {
		Set<String> used = new HashSet<>();
		for (PictureRecord record : PictureClientData.records()) {
			if (!PictureClientData.deletedMedia().contains(record.mediaId())) {
				used.add(record.mediaId());
			}
		}
		PictureMediaCache.retainMedia(used);
		Set<String> available = new HashSet<>();
		for (PictureLibrary.Entry entry : PictureClientData.availableEntries()) {
			available.add(entry.id());
		}
		PictureThumbnailCache.retainOnly(available);
	}

	public static void clearAll() {
		PictureMediaCache.clearAll();
		PictureThumbnailCache.clearAll();
	}

	private static void render(WorldRenderContext context) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level == null || context.consumers() == null) {
			return;
		}
		List<PictureRecord> records = PictureClientData.records();
		if (records.isEmpty()) {
			return;
		}
		ResourceLocation dimension = minecraft.level.dimension().location();
		Set<String> deleted = PictureClientData.deletedMedia();
		Frustum frustum = context.frustum();
		Vec3 camera = context.camera().getPosition();
		// 与 Phase6ClientData 的连线同一套坐标约定：AFTER_TRANSLUCENT 的 matrixStack 已带相机旋转，
		// 这里用单位矩阵，坐标按「世界坐标 - 相机位置」传。
		PoseStack matrices = new PoseStack();
		PoseStack.Pose pose = matrices.last();
		long now = System.currentTimeMillis();
		for (PictureRecord record : records) {
			if (!record.dimension().equals(dimension) || deleted.contains(record.mediaId())) {
				continue;
			}
			AABB bounds = wallBounds(record);
			if (bounds == null || (frustum != null && !frustum.isVisible(bounds))) {
				continue;
			}
			PictureMediaCache.MediaFrames media = PictureMediaCache.get(record.mediaId());
			if (media == null || media.textures.length == 0) {
				continue;
			}
			ResourceLocation texture = media.textures[media.frameIndex(now)];
			VertexConsumer buffer = context.consumers().getBuffer(RenderType.entityTranslucent(texture));
			emitWallCells(buffer, pose, camera, minecraft.level, record);
		}
	}

	/** 一面墙在实体空间里的包围盒（含少量贴面厚度余量），用于视锥剔除。 */
	private static AABB wallBounds(PictureRecord record) {
		double yMin = record.yMin();
		double yMax = record.yMax() + 1.0D;
		double pad = 0.05D;
		Direction facing = record.facing();
		Direction.Axis tangentAxis = record.tangentAxis();
		double plane;
		switch (facing) {
			case NORTH -> plane = record.planeZ() + 15.0D / 16.0D - PLANE_OFFSET;
			case SOUTH -> plane = record.planeZ() + 1.0D / 16.0D + PLANE_OFFSET;
			case EAST -> plane = record.planeX() + 1.0D / 16.0D + PLANE_OFFSET;
			case WEST -> plane = record.planeX() + 15.0D / 16.0D - PLANE_OFFSET;
			default -> {
				return null;
			}
		}
		if (tangentAxis == Direction.Axis.X) {
			return new AABB(record.tMin(), yMin, plane - pad,
					record.tMax() + 1.0D, yMax, plane + pad);
		}
		return new AABB(plane - pad, yMin, record.tMin(),
				plane + pad, yMax, record.tMax() + 1.0D);
	}

	private static void emitWallCells(VertexConsumer buffer, PoseStack.Pose pose, Vec3 camera,
			ClientLevel level, PictureRecord record) {
		Direction facing = record.facing();
		Direction.Axis tangentAxis = record.tangentAxis();
		Direction rightDir = facing.getCounterClockWise();
		Direction tangentPositive = tangentAxis == Direction.Axis.X ? Direction.EAST : Direction.SOUTH;
		boolean uIncreasesWithT = rightDir == tangentPositive;

		int tMin = record.tMin();
		int tMax = record.tMax();
		int yMin = record.yMin();
		int yMax = record.yMax();
		double width = tMax - tMin + 1.0D;
		double height = yMax - yMin + 1.0D;

		double planeX;
		double planeZ;
		switch (facing) {
			case NORTH -> {
				planeX = 0.0D;
				planeZ = record.planeZ() + 15.0D / 16.0D - PLANE_OFFSET;
			}
			case SOUTH -> {
				planeX = 0.0D;
				planeZ = record.planeZ() + 1.0D / 16.0D + PLANE_OFFSET;
			}
			case EAST -> {
				planeX = record.planeX() + 1.0D / 16.0D + PLANE_OFFSET;
				planeZ = 0.0D;
			}
			case WEST -> {
				planeX = record.planeX() + 15.0D / 16.0D - PLANE_OFFSET;
				planeZ = 0.0D;
			}
			default -> {
				return;
			}
		}

		double camX = camera.x;
		double camY = camera.y;
		double camZ = camera.z;
		float nx = facing.getStepX();
		float ny = 0.0F;
		float nz = facing.getStepZ();
		BlockPos.MutableBlockPos cell = new BlockPos.MutableBlockPos();

		for (int t = tMin; t <= tMax; t++) {
			for (int y = yMin; y <= yMax; y++) {
				if (tangentAxis == Direction.Axis.X) {
					cell.set(t, y, record.planeZ());
				} else {
					cell.set(record.planeX(), y, t);
				}
				if (!level.isLoaded(cell)) {
					continue;
				}
				BlockState state = level.getBlockState(cell);
				if (!(state.getBlock() instanceof ConcreteSheetBlock)
						|| state.getValue(HorizontalDirectionalBlock.FACING) != facing) {
					continue;
				}

				double leftT;
				double rightT;
				float uLeft;
				if (uIncreasesWithT) {
					leftT = t;
					rightT = t + 1;
					uLeft = (float) ((t - tMin) / width);
				} else {
					leftT = t + 1;
					rightT = t;
					uLeft = (float) ((tMax - t) / width);
				}
				float uRight = uLeft + (float) (1.0D / width);
				double yBottom = y;
				double yTop = y + 1;
				float vTop = (float) ((yMax - y) / height);
				float vBottom = vTop + (float) (1.0D / height);

				if (tangentAxis == Direction.Axis.X) {
					double z = planeZ;
					vertex(buffer, pose, leftT - camX, yTop - camY, z - camZ, uLeft, vTop, nx, ny, nz);
					vertex(buffer, pose, leftT - camX, yBottom - camY, z - camZ, uLeft, vBottom, nx, ny, nz);
					vertex(buffer, pose, rightT - camX, yBottom - camY, z - camZ, uRight, vBottom, nx, ny, nz);
					vertex(buffer, pose, rightT - camX, yTop - camY, z - camZ, uRight, vTop, nx, ny, nz);
				} else {
					double x = planeX;
					vertex(buffer, pose, x - camX, yTop - camY, leftT - camZ, uLeft, vTop, nx, ny, nz);
					vertex(buffer, pose, x - camX, yBottom - camY, leftT - camZ, uLeft, vBottom, nx, ny, nz);
					vertex(buffer, pose, x - camX, yBottom - camY, rightT - camZ, uRight, vBottom, nx, ny, nz);
					vertex(buffer, pose, x - camX, yTop - camY, rightT - camZ, uRight, vTop, nx, ny, nz);
				}
			}
		}
	}

	private static void vertex(VertexConsumer buffer, PoseStack.Pose pose, double x, double y, double z,
			float u, float v, float nx, float ny, float nz) {
		buffer.vertex(pose.pose(), (float) x, (float) y, (float) z)
				.color(255, 255, 255, 255)
				.uv(u, v)
				.overlayCoords(OVERLAY_U, OVERLAY_V)
				.uv2(LightTexture.FULL_BRIGHT)
				.normal(pose.normal(), nx, ny, nz)
				.endVertex();
	}
}