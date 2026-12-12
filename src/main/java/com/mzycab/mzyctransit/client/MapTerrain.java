package com.mzycab.mzyctransit.client;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * 相位板地图的底图：把每个区块俯视图画成一张 16×16 的贴图再铺上去。
 *
 * <p>做法与 MTR 仪表板的世界地图一致：取该列高度图最上面那一格的方块地图色，
 * 三个通道各除以 1.5 压暗一点，按 ABGR 写进 {@link NativeImage}，每 2 秒刷新一次，
 * 区块卸载就把贴图释放掉。</p>
 */
final class MapTerrain {
	private static final int CHUNK = 16;
	private static final int UPDATE_TICKS = 40;
	private static final double DIM = 1.5D;

	private static final class Tile {
		private final int chunkX;
		private final int chunkZ;
		private final ResourceLocation id;
		private final NativeImage image;
		private final DynamicTexture texture;

		private Tile(int chunkX, int chunkZ, ResourceLocation id, NativeImage image, DynamicTexture texture) {
			this.chunkX = chunkX;
			this.chunkZ = chunkZ;
			this.id = id;
			this.image = image;
			this.texture = texture;
		}
	}

	private final Map<Long, Tile> tiles = new HashMap<>();
	private double timer = -1.0D;

	private static long key(int chunkX, int chunkZ) {
		return ((long) chunkX << 32) ^ (chunkZ & 0xFFFFFFFFL);
	}

	void tick(Level level, LocalPlayer player, float partialTick, double viewMinX, double viewMinZ, double viewMaxX,
			double viewMaxZ) {
		if (this.timer < 0.0D || this.timer >= UPDATE_TICKS) {
			this.timer = 0.0D;
			this.update(level, player, viewMinX, viewMinZ, viewMaxX, viewMaxZ);
			// 区块卸载才释放贴图：2 秒查一次就够了，不必每 tick 把所有瓦片查一遍
			final var source = level.getChunkSource();
			final Iterator<Map.Entry<Long, Tile>> iterator = this.tiles.entrySet().iterator();
			while (iterator.hasNext()) {
				final Tile tile = iterator.next().getValue();
				if (source.getChunk(tile.chunkX, tile.chunkZ, ChunkStatus.FULL, false) == null) {
					Minecraft.getInstance().getTextureManager().release(tile.id);
					tile.texture.close();
					iterator.remove();
				}
			}
		}
		this.timer += partialTick;
	}

	private void update(Level level, LocalPlayer player, double viewMinX, double viewMinZ, double viewMaxX,
			double viewMaxZ) {
		final int radius = Minecraft.getInstance().options.getEffectiveRenderDistance() + 1;
		final var source = level.getChunkSource();
		final BlockPos center = player.blockPosition();
		for (int i = -radius; i <= radius; i++) {
			for (int j = -radius; j <= radius; j++) {
				final int chunkX = Math.floorDiv(center.getX() + i * CHUNK, CHUNK);
				final int chunkZ = Math.floorDiv(center.getZ() + j * CHUNK, CHUNK);
				if (source.getChunk(chunkX, chunkZ, ChunkStatus.FULL, false) == null) {
					continue;
				}
				Tile tile = this.tiles.get(key(chunkX, chunkZ));
				if (tile == null) {
					// 新瓦片照旧立刻画好：缩小地图时不会先看到一块空白
					tile = this.create(chunkX, chunkZ);
					this.tiles.put(key(chunkX, chunkZ), tile);
					fill(level, tile);
					tile.texture.upload();
					continue;
				}
				// 已经在用的瓦片只重画视野内的，视野外看不见，重算纯属浪费
				final int tileMinX = chunkX * CHUNK;
				final int tileMinZ = chunkZ * CHUNK;
				if (tileMinX + CHUNK < viewMinX || tileMinX > viewMaxX || tileMinZ + CHUNK < viewMinZ
						|| tileMinZ > viewMaxZ) {
					continue;
				}
				fill(level, tile);
				tile.texture.upload();
			}
		}
	}

	private Tile create(int chunkX, int chunkZ) {
		final NativeImage image = new NativeImage(CHUNK, CHUNK, false);
		final DynamicTexture texture = new DynamicTexture(image);
		final ResourceLocation id = new ResourceLocation("mzyctransit",
				"map/chunk_" + chunkX + "_" + chunkZ);
		Minecraft.getInstance().getTextureManager().register(id, texture);
		return new Tile(chunkX, chunkZ, id, image, texture);
	}

	private static void fill(Level level, Tile tile) {
		final int startX = tile.chunkX * CHUNK;
		final int startZ = tile.chunkZ * CHUNK;
		// 一张瓦片 256 格，逐格 new BlockPos 就是每次刷新上万个短命对象，这里复用同一个可变坐标
		final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		for (int dx = 0; dx < CHUNK; dx++) {
			for (int dz = 0; dz < CHUNK; dz++) {
				final int blockX = startX + dx;
				final int blockZ = startZ + dz;
				final int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, blockX, blockZ) - 1;
				cursor.set(blockX, y, blockZ);
				final int rgb = level.getBlockState(cursor).getMapColor(level, cursor).col;
				tile.image.setPixelRGBA(dx, dz, abgr(dim(rgb)));
			}
		}
	}

	private static int dim(int rgb) {
		final int r = (int) ((rgb >> 16 & 0xFF) / DIM);
		final int g = (int) ((rgb >> 8 & 0xFF) / DIM);
		final int b = (int) ((rgb & 0xFF) / DIM);
		return r << 16 | g << 8 | b;
	}

	/** NativeImage 的像素是 ABGR，地图色是 RGB，这里换一下字节序。 */
	private static int abgr(int rgb) {
		final int r = rgb >> 16 & 0xFF;
		final int g = rgb >> 8 & 0xFF;
		final int b = rgb & 0xFF;
		return 0xFF000000 | b << 16 | g << 8 | r;
	}

	void draw(GuiGraphics guiGraphics, double scale, double centerX, double centerZ, int originX, int originY,
			int width, int height) {
		final double originCenterX = originX + width / 2.0D;
		final double originCenterZ = originY + height / 2.0D;
		for (Tile tile : this.tiles.values()) {
			final double worldX = tile.chunkX * CHUNK;
			final double worldZ = tile.chunkZ * CHUNK;
			final double x1 = originCenterX + (worldX - centerX) * scale;
			final double z1 = originCenterZ + (worldZ - centerZ) * scale;
			final double x2 = originCenterX + (worldX + CHUNK - centerX) * scale;
			final double z2 = originCenterZ + (worldZ + CHUNK - centerZ) * scale;
			if (x2 < originX || x1 > originX + width || z2 < originY || z1 > originY + height) {
				continue;
			}
			final int left = (int) Math.round(x1);
			final int top = (int) Math.round(z1);
			final int tileWidth = (int) Math.round(x2) - left;
			final int tileHeight = (int) Math.round(z2) - top;
			if (tileWidth <= 0 || tileHeight <= 0) {
				continue;
			}
			guiGraphics.blit(tile.id, left, top, tileWidth, tileHeight, 0.0F, 0.0F, CHUNK, CHUNK, CHUNK, CHUNK);
		}
	}

	void dispose() {
		for (Tile tile : this.tiles.values()) {
			Minecraft.getInstance().getTextureManager().release(tile.id);
			tile.texture.close();
		}
		this.tiles.clear();
		this.timer = -1.0D;
	}
}
