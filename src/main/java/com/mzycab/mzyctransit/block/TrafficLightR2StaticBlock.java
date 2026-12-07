package com.mzycab.mzyctransit.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;

public class TrafficLightR2StaticBlock extends TrafficLightR2PlanBlock implements FixedPhaseLight {
   private final Display fixed;

   public TrafficLightR2StaticBlock(Properties properties) {
      this(properties, Display.RED);
   }

   public TrafficLightR2StaticBlock(Properties properties, Display fixed) {
      super(properties, TrafficLightPlan.Axis.NS, 1);
      this.fixed = fixed;
   }

   @Override
   public Display phaseOf(long gameTime) {
      return this.fixed;
   }

   @Override
   public int greenRemaining(long gameTime) {
      return 0;
   }

   @Override
   public int greenRemainingAt(Level level, BlockPos pos, long gameTime) {
      return 0;
   }

   @Override
   public Display fixedDisplay() {
      return this.fixed;
   }
}
