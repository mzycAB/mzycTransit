package com.mzycab.mzyctransit.client;

import com.mojang.blaze3d.platform.NativeImage;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Map.Entry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkSource;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap.Types;

final class MapTerrain {
   private static final int CHUNK = 16;
   private static final int UPDATE_TICKS = 40;
   private static final double DIM = 1.5;
   private final Map<Long, MapTerrain.Tile> tiles = new HashMap<>();
   private double timer = -1.0;

   private static long key(int chunkX, int chunkZ) {
      return (long)chunkX << 32 ^ (long)chunkZ & 4294967295L;
   }

   void tick(Level level, LocalPlayer player, float partialTick, double viewMinX, double viewMinZ, double viewMaxX, double viewMaxZ) {
      if (this.timer < 0.0 || this.timer >= 40.0) {
         this.timer = 0.0;
         this.update(level, player, viewMinX, viewMinZ, viewMaxX, viewMaxZ);
         ChunkSource source = level.getChunkSource();
         Iterator<Entry<Long, MapTerrain.Tile>> iterator = this.tiles.entrySet().iterator();

         while (iterator.hasNext()) {
            MapTerrain.Tile tile = iterator.next().getValue();
            if (source.getChunk(tile.chunkX, tile.chunkZ, ChunkStatus.FULL, false) == null) {
               Minecraft.getInstance().getTextureManager().release(tile.id);
               tile.texture.close();
               iterator.remove();
            }
         }
      }

      this.timer += (double)partialTick;
   }

   private void update(Level level, LocalPlayer player, double viewMinX, double viewMinZ, double viewMaxX, double viewMaxZ) {
      int radius = Minecraft.getInstance().options.getEffectiveRenderDistance() + 1;
      ChunkSource source = level.getChunkSource();
      BlockPos center = player.blockPosition();

      for (int i = -radius; i <= radius; i++) {
         for (int j = -radius; j <= radius; j++) {
            int chunkX = Math.floorDiv(center.getX() + i * 16, 16);
            int chunkZ = Math.floorDiv(center.getZ() + j * 16, 16);
            if (source.getChunk(chunkX, chunkZ, ChunkStatus.FULL, false) != null) {
               MapTerrain.Tile tile = this.tiles.get(key(chunkX, chunkZ));
               if (tile == null) {
                  tile = this.create(chunkX, chunkZ);
                  this.tiles.put(key(chunkX, chunkZ), tile);
                  fill(level, tile);
                  tile.texture.upload();
               } else {
                  int tileMinX = chunkX * 16;
                  int tileMinZ = chunkZ * 16;
                  if (!((double)(tileMinX + 16) < viewMinX)
                     && !((double)tileMinX > viewMaxX)
                     && !((double)(tileMinZ + 16) < viewMinZ)
                     && !((double)tileMinZ > viewMaxZ)) {
                     fill(level, tile);
                     tile.texture.upload();
                  }
               }
            }
         }
      }
   }

   private MapTerrain.Tile create(int chunkX, int chunkZ) {
      NativeImage image = new NativeImage(16, 16, false);
      DynamicTexture texture = new DynamicTexture(() -> "mzyctransit map " + chunkX + "_" + chunkZ, image);
      Identifier id = Identifier.fromNamespaceAndPath("mzyctransit", "map/chunk_" + chunkX + "_" + chunkZ);
      Minecraft.getInstance().getTextureManager().register(id, texture);
      return new MapTerrain.Tile(chunkX, chunkZ, id, image, texture);
   }

   private static void fill(Level level, MapTerrain.Tile tile) {
      int startX = tile.chunkX * 16;
      int startZ = tile.chunkZ * 16;
      BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

      for (int dx = 0; dx < 16; dx++) {
         for (int dz = 0; dz < 16; dz++) {
            int blockX = startX + dx;
            int blockZ = startZ + dz;
            int y = level.getHeight(Types.MOTION_BLOCKING, blockX, blockZ) - 1;
            cursor.set(blockX, y, blockZ);
            int rgb = level.getBlockState(cursor).getMapColor(level, cursor).col;
            tile.image.setPixelABGR(dx, dz, abgr(dim(rgb)));
         }
      }
   }

   private static int dim(int rgb) {
      int r = (int)((double)(rgb >> 16 & 0xFF) / 1.5);
      int g = (int)((double)(rgb >> 8 & 0xFF) / 1.5);
      int b = (int)((double)(rgb & 0xFF) / 1.5);
      return r << 16 | g << 8 | b;
   }

   private static int abgr(int rgb) {
      int r = rgb >> 16 & 0xFF;
      int g = rgb >> 8 & 0xFF;
      int b = rgb & 0xFF;
      return 0xFF000000 | b << 16 | g << 8 | r;
   }

   void draw(GuiGraphicsExtractor guiGraphics, double scale, double centerX, double centerZ, int originX, int originY, int width, int height) {
      double originCenterX = (double)originX + (double)width / 2.0;
      double originCenterZ = (double)originY + (double)height / 2.0;

      for (MapTerrain.Tile tile : this.tiles.values()) {
         double worldX = (double)(tile.chunkX * 16);
         double worldZ = (double)(tile.chunkZ * 16);
         double x1 = originCenterX + (worldX - centerX) * scale;
         double z1 = originCenterZ + (worldZ - centerZ) * scale;
         double x2 = originCenterX + (worldX + 16.0 - centerX) * scale;
         double z2 = originCenterZ + (worldZ + 16.0 - centerZ) * scale;
         if (!(x2 < (double)originX) && !(x1 > (double)(originX + width)) && !(z2 < (double)originY) && !(z1 > (double)(originY + height))) {
            int left = (int)Math.round(x1);
            int top = (int)Math.round(z1);
            int tileWidth = (int)Math.round(x2) - left;
            int tileHeight = (int)Math.round(z2) - top;
            if (tileWidth > 0 && tileHeight > 0) {
               guiGraphics.blit(tile.id, left, top, left + tileWidth, top + tileHeight, 0.0F, 1.0F, 0.0F, 1.0F);
            }
         }
      }
   }

   void dispose() {
      for (MapTerrain.Tile tile : this.tiles.values()) {
         Minecraft.getInstance().getTextureManager().release(tile.id);
         tile.texture.close();
      }

      this.tiles.clear();
      this.timer = -1.0;
   }

   private static final class Tile {
      private final int chunkX;
      private final int chunkZ;
      private final Identifier id;
      private final NativeImage image;
      private final DynamicTexture texture;

      private Tile(int chunkX, int chunkZ, Identifier id, NativeImage image, DynamicTexture texture) {
         this.chunkX = chunkX;
         this.chunkZ = chunkZ;
         this.id = id;
         this.image = image;
         this.texture = texture;
      }
   }
}
