package com.mzycab.mzyctransit.block;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.StateDefinition.Builder;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.Property;

public class TrafficLightR2DisplayBlock extends Block {
   public static final EnumProperty<PedestrianDisplay> STATE = EnumProperty.create("state", PedestrianDisplay.class);
   public static final EnumProperty<Direction> FACING = HorizontalDirectionalBlock.FACING;

   public TrafficLightR2DisplayBlock(Properties properties) {
      super(properties);
      this.registerDefaultState(
         (BlockState)((BlockState)((BlockState)this.stateDefinition.any()).setValue(STATE, PedestrianDisplay.OFF)).setValue(FACING, Direction.NORTH)
      );
   }

   protected void createBlockStateDefinition(Builder<Block, BlockState> builder) {
      builder.add(new Property[]{STATE, FACING});
   }
}
