package com.mzycab.mzyctransit.block.entity;

import com.mzycab.mzyctransit.MzycTransit;
import com.mzycab.mzyctransit.block.Display;
import com.mzycab.mzyctransit.block.TrafficLightC3Block;
import net.minecraft.core.BlockPos;
import net.minecraft.core.BlockPos.MutableBlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

public class TrafficLightDisplayBlockEntity extends BlockEntity {
   public TrafficLightDisplayBlockEntity(BlockPos pos, BlockState state) {
      super(MzycTransit.TRAFFIC_LIGHT_DISPLAY_BE, pos, state);
   }

   public static void ensureDisplayEntities(Level level, LevelChunk chunk) {
      LevelChunkSection[] sections = chunk.getSections();
      MutableBlockPos cursor = new MutableBlockPos();
      int minY = chunk.getMinY();
      int baseX = chunk.getPos().getMinBlockX();
      int baseZ = chunk.getPos().getMinBlockZ();

      for (int index = 0; index < sections.length; index++) {
         LevelChunkSection section = sections[index];
         if (section != null && !section.hasOnlyAir() && section.maybeHas(statex -> statex.getBlock() instanceof TrafficLightC3Block)) {
            int baseY = minY + index * 16;

            for (int y = 0; y < 16; y++) {
               for (int z = 0; z < 16; z++) {
                  for (int x = 0; x < 16; x++) {
                     BlockState state = section.getBlockState(x, y, z);
                     if (state.getBlock() instanceof TrafficLightC3Block && state.getValue(TrafficLightC3Block.DISPLAY) != Display.OFF) {
                        cursor.set(baseX + x, baseY + y, baseZ + z);
                        if (!(chunk.getBlockEntity(cursor) instanceof TrafficLightDisplayBlockEntity)) {
                           chunk.setBlockEntity(new TrafficLightDisplayBlockEntity(cursor.immutable(), state));
                        }
                     }
                  }
               }
            }
         }
      }
   }
}
