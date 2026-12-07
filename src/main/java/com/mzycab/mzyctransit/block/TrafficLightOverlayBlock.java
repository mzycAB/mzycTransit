package com.mzycab.mzyctransit.block;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.StateDefinition.Builder;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.Property;

public class TrafficLightOverlayBlock extends Block {
   public static final EnumProperty<OverlayKind> KIND = EnumProperty.create("kind", OverlayKind.class);
   public static final EnumProperty<Display> DISPLAY = TrafficLightC3Block.DISPLAY;
   public static final EnumProperty<Direction> FACING = HorizontalDirectionalBlock.FACING;

   public TrafficLightOverlayBlock(Properties properties) {
      super(properties);
      this.registerDefaultState(
         (BlockState)((BlockState)((BlockState)((BlockState)this.stateDefinition.any()).setValue(KIND, OverlayKind.C3)).setValue(DISPLAY, Display.OFF))
            .setValue(FACING, Direction.NORTH)
      );
   }

   protected void createBlockStateDefinition(Builder<Block, BlockState> builder) {
      builder.add(new Property[]{KIND, DISPLAY, FACING});
   }
}
