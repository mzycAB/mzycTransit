package com.mzycab.mzyctransit.block;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

public interface ManualButton {
   BooleanProperty PRESSED = BooleanProperty.create("pressed");

   default boolean isPressed(BlockState state) {
      return state.hasProperty(PRESSED) && (Boolean)state.getValue(PRESSED);
   }
}
